package com.dropflow.logistics.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.Set;

/** Qui fait l'appel, d'après le token Keycloak (même règle que M3 et M6). */
@Component
public class CurrentUser {

    // Le personnel voit les colis de tous les marchands
    private static final Set<String> STAFF = Set.of("ROLE_" + SecurityConfig.ADMIN, "ROLE_" + SecurityConfig.LOGISTICS,
            "ROLE_" + SecurityConfig.AGENT, "ROLE_" + SecurityConfig.SUPPORT,
            "ROLE_" + SecurityConfig.FINANCE_AGENT, "ROLE_" + SecurityConfig.SERVICE);

    /**
     * L'agent est celui du token : personne ne peut agir au nom d'un autre, même en écrivant un autre
     * logisticsAgentId dans le corps. Sécurité désactivée : on garde la valeur du corps.
     */
    public String actor(String fromBody) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth instanceof JwtAuthenticationToken token
                ? claimOrSubject(token.getToken(), "preferred_username") : fromBody;
    }

    /** L'id du marchand si l'appelant n'est QUE marchand (claim merchant_id, sinon sub) ; null = aucune limite. */
    public String merchantScope() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken token)
                || token.getAuthorities().stream().anyMatch(a -> STAFF.contains(a.getAuthority()))) {
            return null;
        }
        return claimOrSubject(token.getToken(), "merchant_id");
    }

    /** Le token reçu, à transmettre au microservice appelé (client.FeignTokenRelay) ; null si la sécurité est désactivée. */
    public String accessToken() {
        return SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token
                ? token.getToken().getTokenValue() : null;
    }

    private static String claimOrSubject(Jwt jwt, String claim) {
        String value = jwt.getClaimAsString(claim);
        return value != null && !value.isBlank() ? value : jwt.getSubject();
    }
}
