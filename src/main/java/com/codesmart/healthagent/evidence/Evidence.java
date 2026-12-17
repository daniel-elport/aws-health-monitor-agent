package com.codesmart.healthagent.evidence;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/** One observation the agent actually made, with an id it has to cite. */
public record Evidence(String id, Kind kind, Instant at, String summary) {

    public enum Kind { ALARM, CHANGE, METRIC, LOG, NOTHING_FOUND }

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneOffset.UTC);

    /** How the model gets to see it. */
    public String toLine() {
        return "[%s] %s %s".formatted(id, CLOCK.format(at), summary);
    }
}
