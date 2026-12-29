package com.esprit.microservice.order.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

// Securite de M3 avec Keycloak : M3 est un "OAuth2 Resource Server".
// Chaque requete doit porter un token JWT (en-tete Authorization: Bearer ...) emis par Keycloak (realm "dropflow").
// Sans token valide -> 401 ; token valide mais mauvais role -> 403.
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // Roles du realm Keycloak "dropflow" (Backend/keycloak/dropflow-realm.json)
    static final String ADMIN = "ADMIN";
    static final String AGENT = "AGENT";               // agent du call center
    static final String MERCHANT = "MERCHANT";         // e-commercant
    static final String LOGISTICS = "LOGISTICS";       // logistique (livraison)
    static final String SUPPORT = "SUPPORT";
    static final String FINANCE_AGENT = "FINANCE_AGENT"; // agent financier (M5), lecture seule ici
    static final String SERVICE = "SERVICE";             // appels entre services : M5 lit la commande livree

    // Accessibles sans token : Swagger, sante et infos du service
    private static final String[] PUBLIC = {
            "/actuator/health/**", "/actuator/info", "/actuator/prometheus", "/error",
            "/api/orders/v3/api-docs/**", "/api/orders/swagger-ui/**", "/api/orders/swagger-ui.html"
    };

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, AuthErrorHandlers errors,
                                                   @Value("${dropflow.security.enabled:true}") boolean enabled)
            throws Exception {
        http.csrf(csrf -> csrf.disable())   // API REST sans session ni cookie : pas de CSRF
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

        if (!enabled) {                      // SECURITY_ENABLED=false : tout est ouvert (demo sans Keycloak)
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
            return http.build();
        }

        // L'ordre compte : la premiere regle qui correspond s'applique
        http.authorizeHttpRequests(auth -> auth
                .requestMatchers(PUBLIC).permitAll()
                // Call center : file d'appels, appels, confirmation, annulation
                .requestMatchers(HttpMethod.GET, "/api/orders/queue").hasAnyRole(AGENT, ADMIN)
                .requestMatchers(HttpMethod.POST, "/api/orders/*/calls").hasAnyRole(AGENT, ADMIN)
                .requestMatchers(HttpMethod.PUT, "/api/orders/*/confirm", "/api/orders/*/cancel")
                        .hasAnyRole(AGENT, ADMIN)
                // Cloture apres livraison
                .requestMatchers(HttpMethod.PUT, "/api/orders/*/close").hasAnyRole(LOGISTICS, ADMIN)
                // Modification avant la confirmation (un marchand : ses commandes seulement, voir OrderService.update)
                .requestMatchers(HttpMethod.PUT, "/api/orders/*").hasAnyRole(MERCHANT, AGENT, ADMIN)
                // Suppression d'une saisie par erreur (memes personnes que la creation)
                .requestMatchers(HttpMethod.DELETE, "/api/orders/*").hasAnyRole(MERCHANT, AGENT, ADMIN)
                // Creation d'une commande
                .requestMatchers(HttpMethod.POST, "/api/orders").hasAnyRole(MERCHANT, AGENT, ADMIN)
                // Lecture (liste, detail, historique) ; M6 appelle GET /api/orders/{id} avec le token de son utilisateur
                .requestMatchers(HttpMethod.GET, "/api/orders", "/api/orders/**")
                        .hasAnyRole(AGENT, ADMIN, SUPPORT, MERCHANT, LOGISTICS, FINANCE_AGENT, SERVICE)
                .anyRequest().denyAll())
            .oauth2ResourceServer(oauth -> oauth
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(SecurityConfig::toAuthentication))
                    .authenticationEntryPoint(errors))
            .exceptionHandling(ex -> ex.authenticationEntryPoint(errors).accessDeniedHandler(errors));
        return http.build();
    }

    // Convertisseur de roles : Spring ne lit pas tout seul les roles de Keycloak.
    // Le token contient  "realm_access": { "roles": ["AGENT", ...] }  ->  autorites ROLE_AGENT, ...
    // (hasRole("AGENT") cherche l'autorite ROLE_AGENT)
    static JwtAuthenticationToken toAuthentication(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess != null && realmAccess.get("roles") instanceof Collection<?> roles) {
            for (Object role : roles) {
                authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
            }
        }
        return new JwtAuthenticationToken(jwt, authorities, jwt.getClaimAsString("preferred_username"));
    }
}
