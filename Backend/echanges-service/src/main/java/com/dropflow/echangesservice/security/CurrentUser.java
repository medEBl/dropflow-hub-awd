package com.dropflow.echangesservice.security;

import com.dropflow.echangesservice.exception.MissingActorException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.Set;

/**
 * Who is calling, read from the Keycloak token.
 * <ul>
 *   <li>{@link #actor}: with a token, the actor fields of the body (requestedBy, inspectorAgentId, decidedBy,
 *       cancelledBy) are replaced by the token's {@code preferred_username}, so nobody can act in someone else's
 *       name. Without a token (security disabled) the body value is used.</li>
 *   <li>{@link #merchantScope}: a caller whose only M6 role is MERCHANT sees and changes only its own exchanges.</li>
 * </ul>
 */
@Component
public class CurrentUser {

    private static final Set<String> STAFF = Set.of(
            "ROLE_" + Roles.ADMIN, "ROLE_" + Roles.AGENT, "ROLE_" + Roles.LOGISTICS, "ROLE_" + Roles.SUPPORT);

    private final String merchantIdClaim;

    public CurrentUser(@Value("${dropflow.security.merchant-id-claim:merchant_id}") String merchantIdClaim) {
        this.merchantIdClaim = merchantIdClaim;
    }

    /** The token's username, else the body value; 400 if neither is given. */
    public String actor(String fromBody, String field) {
        Optional<Jwt> jwt = jwt();
        if (jwt.isPresent()) {
            String username = jwt.get().getClaimAsString("preferred_username");
            return username != null && !username.isBlank() ? username : jwt.get().getSubject();
        }
        if (fromBody == null || fromBody.isBlank()) {
            throw new MissingActorException(field);
        }
        return fromBody.trim();
    }

    /** The caller's merchant id when it may only see its own data; empty for staff or without a token. */
    public Optional<String> merchantScope() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken token)) {
            return Optional.empty();
        }
        boolean staff = token.getAuthorities().stream().anyMatch(a -> STAFF.contains(a.getAuthority()));
        if (staff) {
            return Optional.empty();
        }
        String merchantId = token.getToken().getClaimAsString(merchantIdClaim);
        return Optional.of(merchantId != null && !merchantId.isBlank() ? merchantId : token.getToken().getSubject());
    }

    /** Raw access token, to forward to M1. */
    public Optional<String> accessToken() {
        return jwt().map(Jwt::getTokenValue);
    }

    private static Optional<Jwt> jwt() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth instanceof JwtAuthenticationToken token ? Optional.of(token.getToken()) : Optional.empty();
    }
}
