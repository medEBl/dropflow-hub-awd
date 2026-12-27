package com.dropflow.support.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.Set;

/** Who is calling, read from the Keycloak token: nobody can write in someone else's name. */
@Component
public class CurrentUser {

    private static final Set<String> STAFF = Set.of("ROLE_" + Roles.ADMIN, "ROLE_" + Roles.SUPPORT);

    private final String merchantIdClaim;

    public CurrentUser(@Value("${dropflow.security.merchant-id-claim:merchant_id}") String merchantIdClaim) {
        this.merchantIdClaim = merchantIdClaim;
    }

    /** "demo" only when security is switched off (demo without Keycloak). */
    public String username() {
        return token().map(JwtAuthenticationToken::getName).orElse("demo");
    }

    /** The caller's merchant id when it may only see its own tickets; empty for support, admin, or without a token. */
    public Optional<String> merchantScope() {
        return token()
                .filter(token -> token.getAuthorities().stream().noneMatch(a -> STAFF.contains(a.getAuthority())))
                .map(token -> {
                    String merchantId = token.getToken().getClaimAsString(merchantIdClaim);
                    return merchantId != null && !merchantId.isBlank() ? merchantId : token.getToken().getSubject();
                });
    }

    private static Optional<JwtAuthenticationToken> token() {
        return SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token
                ? Optional.of(token) : Optional.empty();
    }
}
