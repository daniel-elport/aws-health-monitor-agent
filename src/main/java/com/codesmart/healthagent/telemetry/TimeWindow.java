package com.codesmart.healthagent.telemetry;

import java.time.Duration;
import java.time.Instant;

/** The slice of time an investigation may look at. Bounded, because log queries are billed by volume. */
public record TimeWindow(Instant from, Instant to) {

    public static final Duration MAX = Duration.ofHours(24);

    public TimeWindow {
        if (!from.isBefore(to)) {
            throw new IllegalArgumentException("Window must start before it ends");
        }
        if (Duration.between(from, to).compareTo(MAX) > 0) {
            throw new IllegalArgumentException("Window must not exceed " + MAX.toHours() + " hours");
        }
    }

    public boolean contains(Instant instant) {
        return !instant.isBefore(from) && instant.isBefore(to);
    }
}
