package com.codesmart.healthagent.telemetry.aws;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("health-agent")
public record AwsProperties(@NotEmpty List<@Valid MonitoredService> services) {
}
