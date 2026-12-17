package com.codesmart.healthagent.telemetry.aws;

import com.codesmart.healthagent.telemetry.Metric;
import com.codesmart.healthagent.telemetry.MetricSeries;
import com.codesmart.healthagent.telemetry.MetricSeries.Point;
import com.codesmart.healthagent.telemetry.TimeWindow;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import software.amazon.awssdk.services.cloudwatch.CloudWatchClient;
import software.amazon.awssdk.services.cloudwatch.model.Dimension;
import software.amazon.awssdk.services.cloudwatch.model.MetricDataQuery;
import software.amazon.awssdk.services.cloudwatch.model.ScanBy;

final class Metrics {

    private static final String ALB = "AWS/ApplicationELB";

    private final CloudWatchClient cloudWatch;

    Metrics(CloudWatchClient cloudWatch) {
        this.cloudWatch = cloudWatch;
    }

    MetricSeries read(MonitoredService service, Metric metric, TimeWindow window) {
        List<MetricDataQuery> queries = queries(service, metric, period(window));
        List<Point> points = new ArrayList<>();
        if (!queries.isEmpty()) {
            cloudWatch.getMetricDataPaginator(r -> r.metricDataQueries(queries).scanBy(ScanBy.TIMESTAMP_ASCENDING)
                            .startTime(window.from()).endTime(window.to()))
                    .metricDataResults().forEach(result -> {
                        for (int i = 0; i < result.timestamps().size(); i++) {
                            points.add(new Point(result.timestamps().get(i), result.values().get(i)));
                        }
                    });
        }
        return new MetricSeries(service.name(), metric, points);
    }

    /** One value per minute for short windows, coarser for long ones, so that a chart never gets crowded. */
    private static int period(TimeWindow window) {
        long hours = Duration.between(window.from(), window.to()).toHours();
        return hours <= 8 ? 60 : 300;
    }

    private static List<MetricDataQuery> queries(MonitoredService service, Metric metric, int period) {
        Map<String, String> alb = dimensions("LoadBalancer", service.loadBalancer());
        Map<String, String> database = dimensions("DBInstanceIdentifier", service.dbInstance());
        Map<String, String> ecs = service.ecsCluster() == null || service.ecsService() == null ? Map.of()
                : Map.of("ClusterName", service.ecsCluster(), "ServiceName", service.ecsService());

        return switch (metric) {
            case LATENCY_P99_MS -> alb.isEmpty() ? List.of() : List.of(
                    raw("seconds", ALB, "TargetResponseTime", "p99", alb, period),
                    result("seconds * 1000"));
            case REQUESTS_PER_MINUTE -> alb.isEmpty() ? List.of() : List.of(
                    raw("requests", ALB, "RequestCount", "Sum", alb, period),
                    result("requests / (PERIOD(requests) / 60)"));
            case ERROR_RATE_PERCENT -> alb.isEmpty() ? List.of() : List.of(
                    raw("requests", ALB, "RequestCount", "Sum", alb, period),
                    raw("errors", ALB, "HTTPCode_Target_5XX_Count", "Sum", alb, period),
                    // The error metric has no value at all while there are no errors.
                    result("100 * FILL(errors, 0) / requests"));
            case CPU_PERCENT -> ecs.isEmpty() ? List.of() : List.of(
                    raw("cpu", "AWS/ECS", "CPUUtilization", "Average", ecs, period), result("cpu"));
            case DB_CONNECTIONS -> database.isEmpty() ? List.of() : List.of(
                    raw("connections", "AWS/RDS", "DatabaseConnections", "Maximum", database, period),
                    result("connections"));
        };
    }

    private static Map<String, String> dimensions(String name, String value) {
        return value == null ? Map.of() : Map.of(name, value);
    }

    private static MetricDataQuery raw(String id, String namespace, String name, String statistic,
                                       Map<String, String> dimensions, int period) {
        return MetricDataQuery.builder().id(id).returnData(false)
                .metricStat(stat -> stat.stat(statistic).period(period)
                        .metric(metric -> metric.namespace(namespace).metricName(name)
                                .dimensions(dimensions.entrySet().stream()
                                        .map(d -> Dimension.builder().name(d.getKey()).value(d.getValue()).build())
                                        .toList())))
                .build();
    }

    private static MetricDataQuery result(String expression) {
        return MetricDataQuery.builder().id("result").expression(expression).returnData(true).build();
    }
}
