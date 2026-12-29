package com.dropflow.m2.config;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Resource Server OAuth2 (JWT Keycloak), comme les autres services.
 * - Webhooks : publics, chaque requête est authentifiée par sa signature HMAC (vérifiée dans WebhookService).
 * - Gestion des boutiques : rôles ADMIN, MERCHANT (alias ECOMMERCANT) ou SUPPORT.
 * dropflow.security.enabled=false (profil local, sans Keycloak) ouvre tout pour la démonstration.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String[] PUBLIC = {
            "/actuator/health/**", "/actuator/info", "/actuator/prometheus", "/error",
            "/api/integrations/v3/api-docs/**", "/api/integrations/swagger-ui/**", "/api/integrations/swagger-ui.html"
    };

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, AuthErrorHandlers errors,
                                            @Value("${dropflow.security.enabled:true}") boolean securityEnabled) throws Exception {
        http.csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

        if (!securityEnabled) {
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
            return http.build();
        }

        http.authorizeHttpRequests(auth -> auth
                .requestMatchers(PUBLIC).permitAll()
                .requestMatchers(HttpMethod.POST, "/api/webhooks/**").permitAll()
                // Créer, modifier, supprimer : l'e-commerçant (ses boutiques seulement, voir ShopService) ou un administrateur
                .requestMatchers(HttpMethod.POST, "/api/integrations/shops").hasAnyRole("ADMIN", "MERCHANT")
                .requestMatchers(HttpMethod.PUT, "/api/integrations/shops/*").hasAnyRole("ADMIN", "MERCHANT")
                .requestMatchers(HttpMethod.DELETE, "/api/integrations/shops/*").hasAnyRole("ADMIN", "MERCHANT")
                .requestMatchers("/api/integrations/**").hasAnyRole("ADMIN", "MERCHANT", "SUPPORT")
                .anyRequest().authenticated())
            .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(
                    token -> new JwtAuthenticationToken(token, realmRoles(token.getClaimAsMap("realm_access")), token.getSubject())))
                .authenticationEntryPoint(errors))
            .exceptionHandling(ex -> ex.authenticationEntryPoint(errors).accessDeniedHandler(errors));
        return http.build();
    }

    /** Anciens noms de rôles des realms du dépôt, alignés sur M1 (KeycloakJwtConverter de m1-product-service). */
    private static final Map<String, String> ALIASES = Map.of("ECOMMERCANT", "MERCHANT", "FOURNISSEUR", "SUPPLIER");

    /** Rôles Keycloak (realm_access.roles) → ROLE_xxx, alias compris. */
    static Collection<GrantedAuthority> realmRoles(Map<String, Object> realmAccess) {
        if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }
        Set<String> names = new LinkedHashSet<>();
        for (Object role : roles) {
            names.add(String.valueOf(role));
            if (ALIASES.containsKey(String.valueOf(role))) {
                names.add(ALIASES.get(String.valueOf(role)));
            }
        }
        return names.stream().map(name -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + name)).toList();
    }
}
