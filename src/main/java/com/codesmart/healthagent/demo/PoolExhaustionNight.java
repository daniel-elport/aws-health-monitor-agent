package com.codesmart.healthagent.demo;

import com.codesmart.healthagent.telemetry.Alarm;
import com.codesmart.healthagent.telemetry.Alarm.State;
import com.codesmart.healthagent.telemetry.Change;
import com.codesmart.healthagent.telemetry.LogDigest;
import com.codesmart.healthagent.telemetry.LogLine;
import com.codesmart.healthagent.telemetry.Metric;
import com.codesmart.healthagent.telemetry.MetricSeries;
import com.codesmart.healthagent.telemetry.MetricSeries.Point;
import com.codesmart.healthagent.telemetry.Telemetry;
import com.codesmart.healthagent.telemetry.TimeWindow;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * A made-up night in which a small configuration change meets a nightly batch job.
 * The change is harmless for hours, which is what makes it worth investigating. From 04:00 on, all is well again.
 */
public final class PoolExhaustionNight implements Telemetry {

    static final Instant MIDNIGHT = Instant.parse("2026-12-01T00:00:00Z");
    static final Instant MORNING = MIDNIGHT.plus(Duration.ofHours(6));

    private static final String CHECKOUT = "checkout";
    private static final String INVENTORY = "inventory";

    private static final int DEPLOYED = 52;
    private static final int JOB_STARTS = 190;
    private static final int JOB_ENDS = 224;

    private final List<Alarm> alarms = List.of(
            new Alarm("checkout-latency-p99", CHECKOUT, at(JOB_STARTS + 4), State.ALARM, "p99 above 1500 ms for 3 minutes"),
            new Alarm("checkout-latency-p99", CHECKOUT, at(JOB_ENDS + 2), State.OK, "p99 back below 1500 ms"));

    private final List<Change> changes = List.of(
            new Change(at(DEPLOYED), "deploy-pipeline", "UpdateService", CHECKOUT, "DB_POOL_MAX changed from 20 to 2"),
            new Change(at(125), "deploy-pipeline", "UpdateService", INVENTORY, "image 1.18.2 to 1.18.3"));

    private final Map<String, List<LogLine>> logs = Map.of(CHECKOUT, checkoutLogs(), INVENTORY, List.of(
            new LogLine(at(126), "INFO Started version 1.18.3")));

    private static Instant at(int minute) {
        return MIDNIGHT.plus(Duration.ofMinutes(minute));
    }

    private static List<LogLine> checkoutLogs() {
        List<LogLine> lines = new ArrayList<>();
        lines.add(new LogLine(at(DEPLOYED + 1), "INFO Started with DB_POOL_MAX=2"));
        lines.add(new LogLine(at(JOB_STARTS), "INFO Nightly reconciliation started, 4 workers, contact ops@example.com"));
        IntStream.range(0, 213).forEach(i -> lines.add(new LogLine(at(JOB_STARTS + 2).plusSeconds(i * 9L),
                "ERROR Connection is not available, request timed out after %d ms".formatted(30_000 + i % 7))));
        lines.add(new LogLine(at(JOB_ENDS), "INFO Nightly reconciliation finished"));
        return lines;
    }

    @Override
    public List<String> services() {
        return List.of(CHECKOUT, INVENTORY);
    }

    @Override
    public List<Alarm> alarms(TimeWindow window) {
        return alarms.stream().filter(alarm -> window.contains(alarm.at())).toList();
    }

    @Override
    public List<Change> changes(TimeWindow window) {
        return changes.stream().filter(change -> window.contains(change.at())).toList();
    }

    @Override
    public List<LogLine> logs(String service, String contains, TimeWindow window, int limit) {
        List<LogLine> matching = logs.get(service).stream()
                .filter(line -> window.contains(line.at()))
                .filter(line -> contains.isEmpty() ? line.message().matches("(ERROR|WARN).*")
                        : line.message().toLowerCase(Locale.ROOT).contains(contains.toLowerCase(Locale.ROOT)))
                .toList();
        return LogDigest.of(matching, limit);
    }

    @Override
    public MetricSeries metric(String service, Metric metric, TimeWindow window) {
        List<Point> points = IntStream.iterate(0, minute -> minute < 360, minute -> minute + 2)
                .filter(minute -> window.contains(at(minute)))
                .mapToObj(minute -> new Point(at(minute), value(service, metric, minute)))
                .toList();
        return new MetricSeries(service, metric, points);
    }

    private static double value(String service, Metric metric, int minute) {
        boolean checkout = service.equals(CHECKOUT);
        double stress = checkout ? stress(minute) : 0;
        double ripple = Math.sin(minute / 7.0) + 0.6 * Math.sin(minute / 2.3);
        return switch (metric) {
            case LATENCY_P99_MS -> Math.round((checkout ? 180 : 95) + 9 * ripple + 4600 * stress);
            case ERROR_RATE_PERCENT -> Math.round(Math.max(0, 0.1 + 0.05 * ripple + 18 * stress) * 10) / 10.0;
            case REQUESTS_PER_MINUTE -> Math.round(90 - 40 * Math.sin(Math.PI * minute / 360) + 5 * ripple);
            case CPU_PERCENT -> Math.round(14 + 2 * ripple + 6 * stress);
            case DB_CONNECTIONS -> checkout && minute > DEPLOYED ? 2 : 20;
        };
    }

    /** Builds up while the batch job takes the connections, and disappears when it ends. */
    private static double stress(int minute) {
        if (minute < JOB_STARTS || minute > JOB_ENDS + 4) {
            return 0;
        }
        if (minute < JOB_STARTS + 10) {
            return (minute - JOB_STARTS) / 10.0;
        }
        return minute <= JOB_ENDS - 2 ? 1 - 0.06 * Math.sin(minute) : (JOB_ENDS + 4 - minute) / 6.0;
    }
}
