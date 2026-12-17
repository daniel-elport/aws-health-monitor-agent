package com.codesmart.healthagent.telemetry;

import java.time.Instant;

/** Something a human or a pipeline changed. Most incidents start with one of these. */
public record Change(Instant at, String actor, String action, String target, String detail) {
}
