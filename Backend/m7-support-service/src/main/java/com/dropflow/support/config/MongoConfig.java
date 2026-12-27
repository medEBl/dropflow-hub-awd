package com.dropflow.support.config;

import org.springframework.boot.mongodb.autoconfigure.MongoClientSettingsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/** MongoDB down: fail after 5 s instead of the driver's 30 s, so that an event reaches its DLQ in seconds, not minutes. */
@Configuration
public class MongoConfig {

    @Bean
    public MongoClientSettingsBuilderCustomizer shortServerSelection() {
        return settings -> settings.applyToClusterSettings(cluster -> cluster.serverSelectionTimeout(5, TimeUnit.SECONDS));
    }
}
