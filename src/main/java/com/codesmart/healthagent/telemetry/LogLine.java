package com.codesmart.healthagent.telemetry;

import java.time.Instant;

/** A log message and how often it occurred, see {@link LogDigest}. */
public record LogLine(Instant at, String message, int times) {

    public LogLine(Instant at, String message) {
        this(at, message, 1);
    }
}
