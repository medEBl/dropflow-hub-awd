package com.dropflow.m2.web;

import java.util.Set;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Qui appelle, lu dans le jeton Keycloak. */
final class Caller {

    /** Le personnel voit les boutiques de tous les e-commerçants. */
    private static final Set<String> STAFF = Set.of("ROLE_ADMIN", "ROLE_SUPPORT");

    private Caller() {
    }

    /** Même règle que M1 (Actor) : claim merchant_id, sinon sub. C'est l'identifiant transmis à M3 dans l'événement. */
    static String merchantId(Authentication authentication) {
        if (!(authentication instanceof JwtAuthenticationToken jwt)) {
            return null;
        }
        String claim = jwt.getToken().getClaimAsString("merchant_id");
        return claim != null && !claim.isBlank() ? claim : jwt.getToken().getSubject();
    }

    /** L'e-commerçant à qui se limiter ; null = pas de limite (personnel, ou sécurité désactivée en local). */
    static String scope(Authentication authentication) {
        boolean unlimited = !(authentication instanceof JwtAuthenticationToken)
                || authentication.getAuthorities().stream().anyMatch(a -> STAFF.contains(a.getAuthority()));
        return unlimited ? null : merchantId(authentication);
    }
}
