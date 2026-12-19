package com.esprit.microservice.order.security;

import com.esprit.microservice.order.exception.BadRequestException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

// Qui fait l'action ? Avec Keycloak, c'est l'utilisateur du token (preferred_username) :
// personne ne peut agir au nom d'un autre agent, meme en ecrivant un autre agentId dans le corps.
// Securite desactivee (SECURITY_ENABLED=false) : on garde l'agentId envoye dans la requete.
@Component
public class CurrentUser {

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
}
