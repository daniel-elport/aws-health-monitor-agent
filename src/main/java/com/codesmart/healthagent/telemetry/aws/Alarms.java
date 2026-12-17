package com.codesmart.healthagent.telemetry.aws;

import com.codesmart.healthagent.telemetry.Alarm;
import com.codesmart.healthagent.telemetry.Alarm.State;
import com.codesmart.healthagent.telemetry.TimeWindow;
import java.util.ArrayList;
import java.util.List;
import software.amazon.awssdk.services.cloudwatch.CloudWatchClient;
import software.amazon.awssdk.services.cloudwatch.model.AlarmHistoryItem;
import software.amazon.awssdk.services.cloudwatch.model.HistoryItemType;
import software.amazon.awssdk.services.cloudwatch.model.MetricAlarm;
import software.amazon.awssdk.services.cloudwatch.model.ScanBy;
import software.amazon.awssdk.services.cloudwatch.model.StateValue;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class Alarms {

    private final CloudWatchClient cloudWatch;
    private final JsonMapper json = new JsonMapper();

    Alarms(CloudWatchClient cloudWatch) {
        this.cloudWatch = cloudWatch;
    }

    /** State changes inside the window, plus alarms that were already active when it began. */
    List<Alarm> of(MonitoredService service, TimeWindow window) {
        List<Alarm> found = new ArrayList<>();
        cloudWatch.describeAlarmsPaginator(r -> r.alarmNamePrefix(service.alarmPrefix())).metricAlarms()
                .forEach(alarm -> found.addAll(of(service, alarm, window)));
        return found;
    }

    private List<Alarm> of(MonitoredService service, MetricAlarm alarm, TimeWindow window) {
        List<Alarm> changes = cloudWatch.describeAlarmHistoryPaginator(r -> r.alarmName(alarm.alarmName())
                        .historyItemType(HistoryItemType.STATE_UPDATE).scanBy(ScanBy.TIMESTAMP_ASCENDING)
                        .startDate(window.from()).endDate(window.to()))
                .alarmHistoryItems().stream()
                .map(item -> parse(service, alarm, item))
                .flatMap(List::stream).toList();

        boolean activeAllAlong = changes.isEmpty() && alarm.stateValue() == StateValue.ALARM
                && alarm.stateUpdatedTimestamp().isBefore(window.from());
        return activeAllAlong
                ? List.of(new Alarm(alarm.alarmName(), service.name(), window.from(), State.ALARM,
                        "active since %s, %s".formatted(alarm.stateUpdatedTimestamp(), alarm.stateReason())))
                : changes;
    }

    /** Going from or to INSUFFICIENT_DATA says nothing about health, so only ALARM and OK count. */
    private List<Alarm> parse(MonitoredService service, MetricAlarm alarm, AlarmHistoryItem item) {
        JsonNode state = json.readTree(item.historyData()).path("newState");
        return switch (state.path("stateValue").asString("")) {
            case "ALARM" -> List.of(new Alarm(alarm.alarmName(), service.name(), item.timestamp(), State.ALARM,
                    state.path("stateReason").asString("")));
            case "OK" -> List.of(new Alarm(alarm.alarmName(), service.name(), item.timestamp(), State.OK,
                    state.path("stateReason").asString("")));
            default -> List.of();
        };
    }
}
