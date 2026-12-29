package com.dropwear.m1.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

import com.dropwear.m1.security.AuthErrorHandlers;
import com.dropwear.m1.security.KeycloakJwtConverter;

/**
 * Resource Server OAuth2 : chaque requête porte un JWT Keycloak vérifié localement (JWKS en cache).
 * Défense en profondeur : l'API Gateway vérifie aussi le jeton ; les rôles fins sont portés par @PreAuthorize
 * et la propriété (supplierId / merchantId) est contrôlée dans les services à partir de l'identité authentifiée.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, AuthErrorHandlers errors,
                                            @Value("${m1.metrics.port:-1}") int metricsPort) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers("/error").permitAll()
                        // Collecte Prometheus sans jeton, uniquement sur le port interne des métriques.
                        .requestMatchers(request -> request.getLocalPort() == metricsPort
                                && "/actuator/prometheus".equals(request.getRequestURI())).permitAll()
                        // Contrat OpenAPI + Swagger UI : la page doit se charger sans jeton (le navigateur ne peut pas en envoyer).
                        // Ils ne donnent accès à aucune donnée : « Try it out » envoie le jeton saisi via « Authorize ».
                        // Désactivables en production avec M1_API_DOCS_ENABLED=false (voir application.yml).
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**", "/docs.html").permitAll()
                        // Publication : le rôle est vérifié avant la validation du corps (403 et non 400 pour un mauvais rôle).
                        .requestMatchers(HttpMethod.POST, "/api/products").hasAnyRole("SUPPLIER", "ADMIN")
                        // Tout le reste (dont /api/products/**) exige un JWT valide ; les rôles sont dans @PreAuthorize.
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(new KeycloakJwtConverter()))
                        .authenticationEntryPoint(errors))
                .exceptionHandling(ex -> ex.authenticationEntryPoint(errors).accessDeniedHandler(errors));
        return http.build();
    }
}
