package com.codesmart.healthagent.telemetry;

import java.time.Instant;

public record Alarm(String name, String service, Instant at, State state, String reason) {

    public enum State { ALARM, OK }
}
