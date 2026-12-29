package com.dropflow.logistics.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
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

/**
 * Sécurité de M4 avec Keycloak (realm "dropflow"), mêmes règles que M3 et M6 : M4 est un "OAuth2 Resource Server".
 * Chaque requête porte un token JWT (Authorization: Bearer ...). Sans token valide : 401 ; mauvais rôle : 403.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // Rôles du realm (Backend/keycloak/dropflow-realm.json)
    static final String ADMIN = "ADMIN";
    static final String LOGISTICS = "LOGISTICS";         // agent logistique : le seul à agir sur les colis (avec ADMIN)
    static final String AGENT = "AGENT";                 // call center
    static final String SUPPORT = "SUPPORT";
    static final String FINANCE_AGENT = "FINANCE_AGENT";
    static final String SERVICE = "SERVICE";             // appels entre microservices
    static final String MERCHANT = "MERCHANT";           // ne voit que ses colis (CurrentUser.merchantScope)

    // Accessibles sans token : santé, infos et Swagger
    private static final String[] PUBLIC = {
            "/actuator/health/**", "/actuator/info", "/actuator/prometheus", "/error",
            "/api/logistics/v3/api-docs/**", "/api/logistics/swagger-ui/**", "/api/logistics/swagger-ui.html"
    };

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, AuthErrorHandlers errors,
                                                   @Value("${dropflow.security.enabled:true}") boolean enabled)
            throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)      // API REST sans session ni cookie
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));

        if (!enabled) {                                 // SECURITY_ENABLED=false : démo de M4 seul, sans Keycloak
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .headers(headers -> headers.frameOptions(HeadersConfigurer.FrameOptionsConfig::sameOrigin)); // console H2
            return http.build();
        }

        // L'ordre compte : la première règle qui correspond s'applique
        http.authorizeHttpRequests(auth -> auth
                .requestMatchers(PUBLIC).permitAll()
                .requestMatchers(HttpMethod.GET, "/api/logistics/parcels/*/label").hasAnyRole(LOGISTICS, ADMIN)
                .requestMatchers(HttpMethod.GET, "/api/logistics/parcels", "/api/logistics/parcels/*")
                        .hasAnyRole(LOGISTICS, ADMIN, AGENT, SUPPORT, FINANCE_AGENT, SERVICE, MERCHANT)
                .requestMatchers("/api/logistics/**").hasAnyRole(LOGISTICS, ADMIN)
                .anyRequest().denyAll())
            .oauth2ResourceServer(oauth -> oauth
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(SecurityConfig::toAuthentication))
                    .authenticationEntryPoint(errors))
            .exceptionHandling(ex -> ex.authenticationEntryPoint(errors).accessDeniedHandler(errors));
        return http.build();
    }

    /** Keycloak met les rôles dans "realm_access": { "roles": ["LOGISTICS"] } => autorité ROLE_LOGISTICS. */
    static JwtAuthenticationToken toAuthentication(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess != null && realmAccess.get("roles") instanceof Collection<?> roles) {
            roles.forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
        }
        return new JwtAuthenticationToken(jwt, authorities, jwt.getClaimAsString("preferred_username"));
    }
}
