package tn.esprit.autoloc.transactionservice.config;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

import tn.esprit.autoloc.transactionservice.security.AuthErrorHandlers;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private static final String[] PUBLIC_ENDPOINTS = {
            "/actuator/health/**",
            "/actuator/info", "/actuator/prometheus",
            "/error",
            "/api/transactions/v3/api-docs/**",
            "/api/transactions/swagger-ui/**",
            "/api/transactions/swagger-ui.html"
    };

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, AuthErrorHandlers errors) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                        // These routes retain their independent TrustedDeliverySource check.
                        .requestMatchers(HttpMethod.POST,
                                "/api/transactions/settlements",
                                "/api/transactions/settlements/delivered",
                                "/api/settlements").permitAll()
                        .requestMatchers("/api/transactions/platform/**", "/api/transactions/refunds")
                                .hasAnyRole("ADMIN", "FINANCE_AGENT")
                        .requestMatchers("/api/transactions/merchant/**", "/api/settlements/merchant/**", "/api/payouts/**")
                                .hasAnyRole("MERCHANT", "ADMIN", "FINANCE_AGENT")
                        .requestMatchers("/api/transactions/supplier/**")
                                .hasAnyRole("SUPPLIER", "ADMIN", "FINANCE_AGENT")
                        .requestMatchers("/api/wallets/**")
                                .hasAnyRole("MERCHANT", "SUPPLIER", "ADMIN", "FINANCE_AGENT")
                        .requestMatchers("/api/settlements/**").hasAnyRole("ADMIN", "FINANCE_AGENT")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(token -> {
                    Map<String, Object> realmAccess = token.getClaimAsMap("realm_access");
                    if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
                        return new JwtAuthenticationToken(token, List.of(), token.getSubject());
                    }
                    List<GrantedAuthority> authorities = roles.stream()
                            .filter(String.class::isInstance)
                            .map(String.class::cast)
                            .map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role))
                            .toList();
                    return new JwtAuthenticationToken(token, authorities, token.getSubject());
                })).authenticationEntryPoint(errors))
                .exceptionHandling(ex -> ex.authenticationEntryPoint(errors).accessDeniedHandler(errors));
        return http.build();
    }
}
