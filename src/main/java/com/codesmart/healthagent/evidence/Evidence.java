package com.codesmart.healthagent.evidence;

import java.time.Instant;

/** One observation the agent actually made, with an id it has to cite. */
public record Evidence(String id, Kind kind, Instant at, String summary) {

    public enum Kind { ALARM, CHANGE, METRIC, LOG, NOTHING_FOUND }
}
