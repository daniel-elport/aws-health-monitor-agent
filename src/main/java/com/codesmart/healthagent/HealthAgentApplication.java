package com.codesmart.healthagent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class HealthAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(HealthAgentApplication.class, args);
    }
}
