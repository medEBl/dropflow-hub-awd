package com.dropwear.m1.security;

import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import com.dropwear.m1.config.M1Properties;

/** Construit l'{@link Actor} à partir de l'authentification Spring Security (jamais depuis le corps de la requête). */
@Component
public class ActorResolver {

    private final M1Properties properties;

    public ActorResolver(M1Properties properties) {
        this.properties = properties;
    }

    public Actor resolve(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new IllegalStateException("Aucune authentification dans le contexte de sécurité");
        }
        Set<String> roles = authentication.getAuthorities().stream()
                .map(a -> a.getAuthority())
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring("ROLE_".length()))
                .collect(Collectors.toUnmodifiableSet());

        String subject = authentication.getName();
        String supplierId = subject;
        String merchantId = subject;
        if (authentication instanceof JwtAuthenticationToken token) {
            Jwt jwt = token.getToken();
            subject = jwt.getSubject() != null ? jwt.getSubject() : subject;
            supplierId = claimOrDefault(jwt, properties.getSecurity().getSupplierIdClaim(), subject);
            merchantId = claimOrDefault(jwt, properties.getSecurity().getMerchantIdClaim(), subject);
        }
        return new Actor(subject, supplierId, merchantId, roles);
    }

    private static String claimOrDefault(Jwt jwt, String claim, String fallback) {
        String value = jwt.getClaimAsString(claim);
        return value != null && !value.isBlank() ? value : fallback;
    }
}
