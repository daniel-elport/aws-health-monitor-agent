package com.codesmart.healthagent.telemetry.aws;

import jakarta.validation.constraints.NotBlank;

/**
 * Where to find the signals of one service. Everything except the name may be missing, then that signal is skipped.
 *
 * @param alarmPrefix  alarms whose name starts with this belong to the service
 * @param loadBalancer ARN suffix, for example {@code app/shop/50dc6c495c0c9188}
 */
public record MonitoredService(@NotBlank String name, String alarmPrefix, String logGroup, String loadBalancer,
                               String ecsCluster, String ecsService, String dbInstance) {

    /** Terraform passes null for what a service does not have, and Spring turns that into an empty text. */
    public MonitoredService {
        alarmPrefix = emptyToNull(alarmPrefix);
        logGroup = emptyToNull(logGroup);
        loadBalancer = emptyToNull(loadBalancer);
        ecsCluster = emptyToNull(ecsCluster);
        ecsService = emptyToNull(ecsService);
        dbInstance = emptyToNull(dbInstance);
    }

    private static String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
