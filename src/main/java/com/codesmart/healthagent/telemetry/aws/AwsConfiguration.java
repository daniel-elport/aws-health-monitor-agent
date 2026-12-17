package com.codesmart.healthagent.telemetry.aws;

import com.codesmart.healthagent.telemetry.Telemetry;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import software.amazon.awssdk.services.cloudtrail.CloudTrailClient;
import software.amazon.awssdk.services.cloudwatch.CloudWatchClient;
import software.amazon.awssdk.services.cloudwatchlogs.CloudWatchLogsClient;

@Configuration(proxyBeanMethods = false)
@Profile("aws")
@EnableConfigurationProperties(AwsProperties.class)
class AwsConfiguration {

    @Bean
    CloudWatchClient cloudWatchClient() {
        return CloudWatchClient.create();
    }

    @Bean
    CloudWatchLogsClient cloudWatchLogsClient() {
        return CloudWatchLogsClient.create();
    }

    @Bean
    CloudTrailClient cloudTrailClient() {
        return CloudTrailClient.create();
    }

    @Bean
    Telemetry telemetry(AwsProperties properties, CloudWatchClient cloudWatch, CloudWatchLogsClient logs,
                        CloudTrailClient cloudTrail) {
        return new AwsTelemetry(properties.services(), new Alarms(cloudWatch), new Metrics(cloudWatch),
                new Logs(logs), new Changes(cloudTrail));
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
