package com.codesmart.healthagent.demo;

import com.codesmart.healthagent.telemetry.Telemetry;
import java.time.Clock;
import java.time.ZoneOffset;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** Recorded telemetry instead of an AWS account. */
@Configuration(proxyBeanMethods = false)
@Profile("demo")
class DemoConfiguration {

    @Bean
    Telemetry telemetry() {
        return new PoolExhaustionNight();
    }

    /** In the demo it is always six in the morning after that night. */
    @Bean
    Clock clock() {
        return Clock.fixed(PoolExhaustionNight.MORNING, ZoneOffset.UTC);
    }

    /** Without a real model, a scripted one shows how the agent works. */
    @Bean
    @ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "none")
    ChatModel scriptedModel() {
        return new ScriptedModel();
    }
}
