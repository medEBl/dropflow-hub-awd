package com.dropflow.echangesservice.client;

import com.dropflow.echangesservice.security.CurrentUser;
import feign.RequestInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;

/**
 * S8: every Feign call (M3, M1) carries the caller's Keycloak token, so M1 can apply its own role rules.
 * The circuit breakers run calls on other threads: config.ResilienceConfig gives them an executor that copies
 * the security context, otherwise the token would be lost there.
 */
@Configuration
public class TokenRelayConfig {

    @Bean
    public RequestInterceptor bearerTokenRelay(CurrentUser currentUser) {
        return template -> currentUser.accessToken()
                .ifPresent(token -> template.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }
}
