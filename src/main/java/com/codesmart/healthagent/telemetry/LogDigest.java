package com.codesmart.healthagent.telemetry;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Folds messages that only differ in numbers or ids into one line with a count. Two hundred identical timeouts are
 * one fact, and the model should not pay for reading it two hundred times.
 */
public final class LogDigest {

    private LogDigest() {
    }

    public static List<LogLine> of(List<LogLine> lines, int limit) {
        Map<String, LogLine> byShape = new LinkedHashMap<>();
        lines.stream().sorted(Comparator.comparing(LogLine::at)).forEach(line -> byShape.merge(shape(line.message()), line,
                (first, next) -> new LogLine(first.at(), first.message(), first.times() + next.times())));

        // Rare messages are often the interesting ones, so order by time and not by count.
        return byShape.values().stream().limit(limit).toList();
    }

    private static String shape(String message) {
        return message.replaceAll("[0-9a-f]{8}-[0-9a-f-]{27}", "#").replaceAll("\\d+", "#");
    }
}
