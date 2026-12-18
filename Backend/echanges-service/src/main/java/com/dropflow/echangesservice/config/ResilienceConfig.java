package com.dropflow.echangesservice.config;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JCircuitBreakerFactory;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JConfigBuilder;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.concurrent.DelegatingSecurityContextExecutorService;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Settings of every circuit breaker created through Spring Cloud CircuitBreaker
 * ("commandes-service" for M3, "produits-service" for M1).
 * <p>
 * Over the last 10 calls, once at least 5 were made, a failure rate of 50% or more opens the circuit:
 * calls go straight to the fallback for 20 s, then 2 trial calls decide whether it closes again.
 * A call taking more than 4 s counts as a failure. The state is a metric: /actuator/metrics/resilience4j.circuitbreaker.state?tag=name:commandes-service&tag=state:open (1.0 = open).
 */
@Configuration
public class ResilienceConfig {

    @Bean
    public Customizer<Resilience4JCircuitBreakerFactory> circuitBreakerDefaults() {
        CircuitBreakerConfig circuitBreaker = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(20))
                .permittedNumberOfCallsInHalfOpenState(2)
                .build();
        TimeLimiterConfig timeLimiter = TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofSeconds(4))
                .build();

        // Calls run on these threads (for the time limiter). The wrapper copies the caller's security context,
        // so the Feign token relay (client.TokenRelayConfig) still finds the Keycloak token there.
        ExecutorService calls = new DelegatingSecurityContextExecutorService(Executors.newCachedThreadPool());

        return factory -> {
            factory.configureExecutorService(calls);
            factory.configureGroupExecutorService(group -> calls);
            factory.configureDefault(id -> new Resilience4JConfigBuilder(id)
                    .circuitBreakerConfig(circuitBreaker)
                    .timeLimiterConfig(timeLimiter)
                    .build());
        };
    }
}
