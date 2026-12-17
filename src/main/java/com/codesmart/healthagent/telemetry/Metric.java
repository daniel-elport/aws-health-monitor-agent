package com.codesmart.healthagent.telemetry;

/** Deliberately a closed list: the model picks a metric, it does not compose arbitrary queries. */
public enum Metric {
    LATENCY_P99_MS,
    ERROR_RATE_PERCENT,
    REQUESTS_PER_MINUTE,
    CPU_PERCENT,
    DB_CONNECTIONS
}
