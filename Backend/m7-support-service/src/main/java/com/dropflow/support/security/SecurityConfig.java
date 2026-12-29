package com.dropflow.support.security;

import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

import static com.dropflow.support.security.Roles.ADMIN;
import static com.dropflow.support.security.Roles.MERCHANT;
import static com.dropflow.support.security.Roles.SUPPORT;

/**
 * M7 is an OAuth2 resource server: every call needs a Keycloak JWT and the role decides what the caller may do
 * (Documentation/contracts/m7.md section 1). {@code dropflow.security.enabled=false} opens everything (demo without
 * Keycloak), like M2 and M6.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String[] PUBLIC = {
            "/actuator/health/**", "/actuator/info", "/actuator/prometheus", "/actuator/metrics/**", "/error",
            "/api/support/v3/api-docs/**", "/api/support/swagger-ui/**", "/api/support/swagger-ui.html"
    };
    private static final String TICKETS = "/api/support/tickets";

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
                // End of a live stream: the caller was already checked when it connected
                .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                .requestMatchers(PUBLIC).permitAll()
                .requestMatchers(HttpMethod.POST, TICKETS).hasAnyRole(MERCHANT, ADMIN)
                .requestMatchers(HttpMethod.PUT, TICKETS + "/*/reply").hasAnyRole(SUPPORT, ADMIN)
                .requestMatchers(HttpMethod.PUT, TICKETS + "/*/close").hasAnyRole(MERCHANT, SUPPORT, ADMIN)
                .requestMatchers(HttpMethod.PUT, TICKETS + "/*").hasAnyRole(MERCHANT, ADMIN)
                .requestMatchers(HttpMethod.DELETE, TICKETS + "/*").hasAnyRole(MERCHANT, ADMIN)
                .requestMatchers(HttpMethod.GET, TICKETS, TICKETS + "/*").hasAnyRole(MERCHANT, SUPPORT, ADMIN)
                // Every role: each caller only gets its own notifications
                .requestMatchers("/api/support/notifications/**").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/events", "/api/events/stats").hasRole(ADMIN)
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
