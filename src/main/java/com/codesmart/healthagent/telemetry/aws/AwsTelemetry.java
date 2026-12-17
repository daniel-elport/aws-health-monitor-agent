package com.codesmart.healthagent.telemetry.aws;

import com.codesmart.healthagent.telemetry.Alarm;
import com.codesmart.healthagent.telemetry.Change;
import com.codesmart.healthagent.telemetry.LogLine;
import com.codesmart.healthagent.telemetry.Metric;
import com.codesmart.healthagent.telemetry.MetricSeries;
import com.codesmart.healthagent.telemetry.Telemetry;
import com.codesmart.healthagent.telemetry.TimeWindow;
import java.util.Comparator;
import java.util.List;

/** CloudWatch and CloudTrail, read only. */
final class AwsTelemetry implements Telemetry {

    private final List<MonitoredService> services;
    private final Alarms alarms;
    private final Metrics metrics;
    private final Logs logs;
    private final Changes changes;

    AwsTelemetry(List<MonitoredService> services, Alarms alarms, Metrics metrics, Logs logs, Changes changes) {
        this.services = List.copyOf(services);
        this.alarms = alarms;
        this.metrics = metrics;
        this.logs = logs;
        this.changes = changes;
    }

    @Override
    public List<String> services() {
        return services.stream().map(MonitoredService::name).toList();
    }

    @Override
    public List<Alarm> alarms(TimeWindow window) {
        return services.stream().filter(service -> service.alarmPrefix() != null)
                .flatMap(service -> alarms.of(service, window).stream())
                .sorted(Comparator.comparing(Alarm::at)).toList();
    }

    @Override
    public List<Change> changes(TimeWindow window) {
        return changes.in(window);
    }

    @Override
    public MetricSeries metric(String service, Metric metric, TimeWindow window) {
        return metrics.read(byName(service), metric, window);
    }

    @Override
    public List<LogLine> logs(String service, String contains, TimeWindow window, int limit) {
        return logs.search(byName(service), contains, window, limit);
    }

    private MonitoredService byName(String name) {
        return services.stream().filter(service -> service.name().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown service " + name));
    }
}
