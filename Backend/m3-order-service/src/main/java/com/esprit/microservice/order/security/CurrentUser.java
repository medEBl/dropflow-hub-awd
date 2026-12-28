package com.esprit.microservice.order.security;

import com.esprit.microservice.order.exception.BadRequestException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.Set;

// Qui fait l'action ? Avec Keycloak, c'est l'utilisateur du token (preferred_username) :
// personne ne peut agir au nom d'un autre agent, meme en ecrivant un autre agentId dans le corps.
// Securite desactivee (SECURITY_ENABLED=false) : on garde l'agentId envoye dans la requete.
@Component
public class CurrentUser {

    // Le personnel voit les commandes de tous les marchands
    private static final Set<String> STAFF = Set.of("ROLE_" + SecurityConfig.ADMIN, "ROLE_" + SecurityConfig.AGENT,
            "ROLE_" + SecurityConfig.LOGISTICS, "ROLE_" + SecurityConfig.SUPPORT,
            "ROLE_" + SecurityConfig.FINANCE_AGENT, "ROLE_" + SecurityConfig.SERVICE);

    public String actor(String fromRequest) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken token) {
            String username = token.getToken().getClaimAsString("preferred_username");
            return username != null && !username.isBlank() ? username : token.getToken().getSubject();
        }
        if (fromRequest == null || fromRequest.isBlank()) {
            throw new BadRequestException("agentId est obligatoire quand la securite est desactivee");
        }
        return fromRequest.trim();
    }

    // Un marchand ne voit que SES commandes : son identifiant est ecrit dans le token (claim merchant_id, sinon sub),
    // meme regle que M1, M2, M6 et M7. Vide pour le personnel, ou quand la securite est desactivee : pas de limite.
    public Optional<String> merchantScope() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken token)
                || token.getAuthorities().stream().anyMatch(a -> STAFF.contains(a.getAuthority()))) {
            return Optional.empty();
        }
        String merchantId = token.getToken().getClaimAsString("merchant_id");
        return Optional.of(merchantId != null && !merchantId.isBlank() ? merchantId : token.getToken().getSubject());
    }
}
