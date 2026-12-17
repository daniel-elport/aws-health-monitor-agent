package com.codesmart.healthagent.telemetry.aws;

import static org.assertj.core.api.Assertions.assertThat;

import com.codesmart.healthagent.telemetry.Alarm;
import com.codesmart.healthagent.telemetry.Alarm.State;
import com.codesmart.healthagent.telemetry.Change;
import com.codesmart.healthagent.telemetry.LogLine;
import com.codesmart.healthagent.telemetry.Metric;
import com.codesmart.healthagent.telemetry.MetricSeries;
import com.codesmart.healthagent.telemetry.TimeWindow;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.support.SpringApplicationJsonEnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import software.amazon.awssdk.services.cloudtrail.CloudTrailClient;
import software.amazon.awssdk.services.cloudtrail.model.Event;
import software.amazon.awssdk.services.cloudtrail.model.LookupEventsRequest;
import software.amazon.awssdk.services.cloudtrail.model.LookupEventsResponse;
import software.amazon.awssdk.services.cloudwatch.CloudWatchClient;
import software.amazon.awssdk.services.cloudwatch.model.AlarmHistoryItem;
import software.amazon.awssdk.services.cloudwatch.model.DescribeAlarmHistoryRequest;
import software.amazon.awssdk.services.cloudwatch.model.DescribeAlarmHistoryResponse;
import software.amazon.awssdk.services.cloudwatch.model.DescribeAlarmsRequest;
import software.amazon.awssdk.services.cloudwatch.model.DescribeAlarmsResponse;
import software.amazon.awssdk.services.cloudwatch.model.GetMetricDataRequest;
import software.amazon.awssdk.services.cloudwatch.model.GetMetricDataResponse;
import software.amazon.awssdk.services.cloudwatch.model.MetricAlarm;
import software.amazon.awssdk.services.cloudwatch.model.MetricDataQuery;
import software.amazon.awssdk.services.cloudwatch.model.StateValue;
import software.amazon.awssdk.services.cloudwatchlogs.CloudWatchLogsClient;
import software.amazon.awssdk.services.cloudwatchlogs.model.FilterLogEventsRequest;
import software.amazon.awssdk.services.cloudwatchlogs.model.FilterLogEventsResponse;
import software.amazon.awssdk.services.cloudwatchlogs.model.FilteredLogEvent;

/** Translation between AWS and the agent, with hand-written stand-ins for the AWS clients. */
class AwsTelemetryTest {

    private static final Instant FROM = Instant.parse("2026-12-01T00:00:00Z");
    private static final TimeWindow WINDOW = new TimeWindow(FROM, FROM.plusSeconds(6 * 3600));
    private static final MonitoredService SHOP = new MonitoredService("shop", "shop-", "/ecs/shop", "app/shop/1",
            "shop", "shop", "shop-db");
    private static final MonitoredService WORKER = new MonitoredService("worker", null, null, null, null, null, null);

    /** The exact shape that infra/main.tf hands to the container. */
    @Test
    void readsTheServicesThatTerraformPassesAsJson() {
        ConfigurableEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("terraform", Map.of("SPRING_APPLICATION_JSON", """
                {"health-agent": {"services": [
                  {"name": "shop", "alarm-prefix": "shop-", "log-group": "/ecs/shop", "load-balancer": "app/shop/1",
                   "ecs-cluster": "shop", "ecs-service": "shop", "db-instance": "shop-db"},
                  {"name": "worker", "alarm-prefix": null, "log-group": null, "load-balancer": null,
                   "ecs-cluster": null, "ecs-service": null, "db-instance": null}]}}""")));
        new SpringApplicationJsonEnvironmentPostProcessor().postProcessEnvironment(environment, null);

        AwsProperties properties = Binder.get(environment).bind("health-agent", AwsProperties.class).get();

        assertThat(properties.services()).containsExactly(SHOP, WORKER);
    }

    @Nested
    class AlarmHistory {

        @Test
        void listsWhenAnAlarmFiredAndRecoveredButNotMissingData() {
            Alarms alarms = new Alarms(cloudWatch(StateValue.OK, FROM.plusSeconds(120),
                    history(60, "ALARM", "too slow"), history(90, "INSUFFICIENT_DATA", "no data"),
                    history(120, "OK", "fast again")));

            assertThat(alarms.of(SHOP, WINDOW)).containsExactly(
                    new Alarm("shop-latency", "shop", FROM.plusSeconds(60), State.ALARM, "too slow"),
                    new Alarm("shop-latency", "shop", FROM.plusSeconds(120), State.OK, "fast again"));
        }

        @Test
        void anAlarmThatHasBeenOnForDaysIsNotOverlooked() {
            Alarms alarms = new Alarms(cloudWatch(StateValue.ALARM, FROM.minusSeconds(86_400)));

            assertThat(alarms.of(SHOP, WINDOW)).singleElement().satisfies(alarm -> {
                assertThat(alarm.state()).isEqualTo(State.ALARM);
                assertThat(alarm.reason()).startsWith("active since 2026-11-30");
            });
        }

        private AlarmHistoryItem history(int second, String state, String reason) {
            return AlarmHistoryItem.builder().timestamp(FROM.plusSeconds(second)).historyData("""
                    {"newState": {"stateValue": "%s", "stateReason": "%s"}}""".formatted(state, reason)).build();
        }

        private CloudWatchClient cloudWatch(StateValue state, Instant since, AlarmHistoryItem... history) {
            return new FakeCloudWatch() {
                @Override
                public DescribeAlarmsResponse describeAlarms(DescribeAlarmsRequest request) {
                    assertThat(request.alarmNamePrefix()).isEqualTo("shop-");
                    return DescribeAlarmsResponse.builder().metricAlarms(MetricAlarm.builder()
                            .alarmName("shop-latency").stateValue(state).stateUpdatedTimestamp(since)
                            .stateReason("threshold crossed").build()).build();
                }

                @Override
                public DescribeAlarmHistoryResponse describeAlarmHistory(DescribeAlarmHistoryRequest request) {
                    return DescribeAlarmHistoryResponse.builder().alarmHistoryItems(history).build();
                }
            };
        }
    }

    @Nested
    class MetricData {

        @Test
        void errorRateTreatsMissingErrorsAsZero() {
            MetricSeries series = new Metrics(new FakeCloudWatch() {
                @Override
                public GetMetricDataResponse getMetricData(GetMetricDataRequest request) {
                    assertThat(request.metricDataQueries()).extracting(MetricDataQuery::returnData)
                            .containsExactly(false, false, true);
                    assertThat(request.metricDataQueries().getLast().expression())
                            .isEqualTo("100 * FILL(errors, 0) / requests");
                    return GetMetricDataResponse.builder().metricDataResults(result ->
                            result.timestamps(FROM, FROM.plusSeconds(60)).values(0.0, 12.5)).build();
                }
            }).read(SHOP, Metric.ERROR_RATE_PERCENT, WINDOW);

            assertThat(series.highest().value()).isEqualTo(12.5);
            assertThat(series.highest().at()).isEqualTo(FROM.plusSeconds(60));
        }

        @Test
        void aServiceWithoutLoadBalancerHasNoLatencyAndCausesNoRequest() {
            assertThat(new Metrics(new FakeCloudWatch()).read(WORKER, Metric.LATENCY_P99_MS, WINDOW).isEmpty()).isTrue();
        }
    }

    @Nested
    class LogSearch {

        @Test
        void textFromTheModelIsSearchedLiterally() {
            assertThat(Logs.pattern("{ $.user = \"x\" }")).isEqualTo("\"{ $.user = \\\"x\\\" }\"");
            assertThat(Logs.pattern("")).contains("?ERROR");
        }

        @Test
        void saysSoWhenThereWereTooManyMessagesToRead() {
            List<LogLine> lines = new Logs(new FakeLogs(Logs.MAX_EVENTS + 1)).search(SHOP, "timeout", WINDOW, 15);

            assertThat(lines).hasSize(2);
            assertThat(lines.getFirst().times()).isEqualTo(Logs.MAX_EVENTS);
            assertThat(lines.getLast().message()).startsWith("Incomplete");
        }

        private record FakeLogs(int events) implements CloudWatchLogsClient {

            @Override
            public FilterLogEventsResponse filterLogEvents(FilterLogEventsRequest request) {
                return FilterLogEventsResponse.builder().events(IntStream.range(0, events).mapToObj(i ->
                        FilteredLogEvent.builder().timestamp(FROM.toEpochMilli() + i).message("timeout " + i + "\n")
                                .build()).toList()).build();
            }

            @Override
            public String serviceName() {
                return "logs";
            }

            @Override
            public void close() {
            }
        }
    }

    @Nested
    class RecentChanges {

        @Test
        void keepsWhatCanAffectAServiceAndDropsTheRest() {
            List<Change> changes = new Changes(new FakeCloudTrail(List.of(
                    event("ecs.amazonaws.com", "UpdateService", 300, "{\"requestParameters\": {\"service\": \"shop\"}}"),
                    event("ecs.amazonaws.com", "SubmitTaskStateChange", 200, "{}"),
                    event("signin.amazonaws.com", "ConsoleLogin", 100, "{}"),
                    event("rds.amazonaws.com", "ModifyDBInstance", 50, "{\"errorCode\": \"AccessDenied\"}"))))
                    .in(WINDOW);

            assertThat(changes).extracting(Change::action).containsExactly("ModifyDBInstance", "UpdateService");
            assertThat(changes).extracting(Change::detail)
                    .containsExactly("failed with AccessDenied", "{\"service\":\"shop\"}");
        }

        private Event event(String source, String name, int second, String record) {
            return Event.builder().eventSource(source).eventName(name).username("jane")
                    .eventTime(FROM.plusSeconds(second)).cloudTrailEvent(record).build();
        }

        private record FakeCloudTrail(List<Event> events) implements CloudTrailClient {

            @Override
            public LookupEventsResponse lookupEvents(LookupEventsRequest request) {
                return LookupEventsResponse.builder().events(events).build();
            }

            @Override
            public String serviceName() {
                return "cloudtrail";
            }

            @Override
            public void close() {
            }
        }
    }

    /** Every operation that a test does not expect fails, because the interface methods throw by default. */
    private static class FakeCloudWatch implements CloudWatchClient {

        @Override
        public String serviceName() {
            return "monitoring";
        }

        @Override
        public void close() {
        }
    }
}
