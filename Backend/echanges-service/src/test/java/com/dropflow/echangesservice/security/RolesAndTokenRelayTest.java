package com.dropflow.echangesservice.security;

import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class RolesAndTokenRelayTest {

    @Autowired
    private RequestInterceptor bearerTokenRelay;

    @Autowired
    private CircuitBreakerFactory<?, ?> circuitBreakers;

    @AfterEach
    void logout() {
        SecurityContextHolder.clearContext();
    }

    private static void login(String tokenValue) {
        Jwt jwt = Jwt.withTokenValue(tokenValue).header("alg", "RS256")
                .claim("preferred_username", "admin1").subject("sub-admin1").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of(), "admin1"));
    }

    @Test
    void realmRolesBecomeSpringRolesWithFrenchAliases() {
        assertThat(Roles.fromRealmAccess(Map.of("roles", List.of("ECOMMERCANT", "AGENT"))))
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_ECOMMERCANT", "ROLE_MERCHANT", "ROLE_AGENT");
        assertThat(Roles.fromRealmAccess(null)).isEmpty();
        assertThat(Roles.fromRealmAccess(Map.of("roles", "not-a-list"))).isEmpty();
    }

    @Test
    void feignCallsCarryTheCallersToken() {
        login("token-123");
        RequestTemplate template = new RequestTemplate();
        bearerTokenRelay.apply(template);
        assertThat(template.headers().get("Authorization")).containsExactly("Bearer token-123");
    }

    @Test
    void noTokenNoHeader() {
        RequestTemplate template = new RequestTemplate();
        bearerTokenRelay.apply(template);
        assertThat(template.headers()).doesNotContainKey("Authorization");
    }

    @Test
    void theCallerStaysLoggedInInsideTheCircuitBreakerThread() {
        login("token-456");
        String callingThread = Thread.currentThread().getName();
        String[] seen = circuitBreakers.create("produits-service").run(() -> {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            return new String[]{Thread.currentThread().getName(), auth == null ? null : auth.getName()};
        });
        assertThat(seen[0]).as("runs on another thread").isNotEqualTo(callingThread);
        assertThat(seen[1]).isEqualTo("admin1");
    }
}
