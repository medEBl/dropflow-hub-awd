package com.dropflow.echangesservice.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

import static com.dropflow.echangesservice.security.Roles.ADMIN;
import static com.dropflow.echangesservice.security.Roles.AGENT;
import static com.dropflow.echangesservice.security.Roles.LOGISTICS;
import static com.dropflow.echangesservice.security.Roles.MERCHANT;
import static com.dropflow.echangesservice.security.Roles.SUPPORT;

/**
 * S8: M6 is an OAuth2 resource server. Every /api/exchanges call needs a Keycloak JWT (realm "dropflow");
 * the role decides what the caller may do. See Documentation/contracts/m6.md section 1.
 * <p>
 * {@code dropflow.security.enabled=false} opens everything (demo without Keycloak), like M2.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String[] PUBLIC = {
            "/actuator/health/**", "/actuator/info", "/actuator/prometheus", "/actuator/metrics/**", "/error",
            "/api/exchanges/v3/api-docs/**", "/api/exchanges/swagger-ui/**", "/api/exchanges/swagger-ui.html",
            // Stubs of M3/M1, only present with the "mock" profile; M6 calls them itself, without a token.
            "/mock/**"
    };

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, ProblemDetailsAuthHandlers problems,
                                                   @Value("${dropflow.security.enabled:true}") boolean enabled) throws Exception {
        http.csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

        if (!enabled) {
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
            return http.build();
        }

        http.authorizeHttpRequests(auth -> auth
                .requestMatchers(PUBLIC).permitAll()
                .requestMatchers(HttpMethod.POST, "/api/exchanges").hasAnyRole(MERCHANT, AGENT, SUPPORT, ADMIN)
                .requestMatchers(HttpMethod.POST, "/api/exchanges/*/inspect").hasAnyRole(LOGISTICS, ADMIN)
                .requestMatchers(HttpMethod.PUT, "/api/exchanges/*/approve", "/api/exchanges/*/reject").hasRole(ADMIN)
                .requestMatchers(HttpMethod.PUT, "/api/exchanges/*/cancel").hasAnyRole(MERCHANT, AGENT, SUPPORT, ADMIN)
                .requestMatchers(HttpMethod.PUT, "/api/exchanges/*").hasAnyRole(MERCHANT, AGENT, SUPPORT, ADMIN)
                .requestMatchers(HttpMethod.DELETE, "/api/exchanges/*").hasAnyRole(MERCHANT, AGENT, SUPPORT, ADMIN)
                .requestMatchers(HttpMethod.GET, "/api/exchanges", "/api/exchanges/**")
                        .hasAnyRole(MERCHANT, AGENT, LOGISTICS, SUPPORT, ADMIN)
                .anyRequest().denyAll())
            .oauth2ResourceServer(oauth -> oauth
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(token -> new JwtAuthenticationToken(
                            token, Roles.fromRealmAccess(token.getClaimAsMap("realm_access")),
                            token.getClaimAsString("preferred_username"))))
                    .authenticationEntryPoint(problems))
            .exceptionHandling(ex -> ex.authenticationEntryPoint(problems).accessDeniedHandler(problems));
        return http.build();
    }
}
