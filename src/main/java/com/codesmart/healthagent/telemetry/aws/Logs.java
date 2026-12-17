package com.codesmart.healthagent.telemetry.aws;

import com.codesmart.healthagent.telemetry.LogDigest;
import com.codesmart.healthagent.telemetry.LogLine;
import com.codesmart.healthagent.telemetry.TimeWindow;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import software.amazon.awssdk.services.cloudwatchlogs.CloudWatchLogsClient;

final class Logs {

    static final int MAX_EVENTS = 2_000;

    private static final String ERRORS_AND_WARNINGS = "?ERROR ?WARN ?Exception ?FATAL";
    private static final int MAX_MESSAGE = 400;

    private final CloudWatchLogsClient logs;

    Logs(CloudWatchLogsClient logs) {
        this.logs = logs;
    }

    List<LogLine> search(MonitoredService service, String contains, TimeWindow window, int limit) {
        if (service.logGroup() == null) {
            return List.of();
        }
        List<LogLine> events = logs.filterLogEventsPaginator(r -> r.logGroupName(service.logGroup())
                        .startTime(window.from().toEpochMilli()).endTime(window.to().toEpochMilli() - 1)
                        .filterPattern(pattern(contains)))
                .events().stream().limit(MAX_EVENTS)
                .map(event -> new LogLine(Instant.ofEpochMilli(event.timestamp()), shorten(event.message())))
                .toList();
        if (events.size() < MAX_EVENTS) {
            return LogDigest.of(events, limit);
        }
        List<LogLine> digest = new ArrayList<>(LogDigest.of(events, limit));
        digest.add(new LogLine(events.getLast().at(), "Incomplete: more than " + MAX_EVENTS
                + " messages match, later ones were not read"));
        return digest;
    }

    /** Quotes make the text a literal. Without them, characters such as braces would be read as a query. */
    static String pattern(String contains) {
        return contains.isEmpty() ? ERRORS_AND_WARNINGS
                : '"' + contains.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }

    private static String shorten(String message) {
        String line = message.strip();
        return line.length() <= MAX_MESSAGE ? line : line.substring(0, MAX_MESSAGE) + "…";
    }
}
