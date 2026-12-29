package com.dropflow.support.security;

import com.dropflow.support.notification.Recipient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/** Who is calling, read from the Keycloak token: nobody can write in someone else's name. */
@Component
public class CurrentUser {

    private static final Set<String> STAFF = Set.of("ROLE_" + Roles.ADMIN, "ROLE_" + Roles.SUPPORT);

    private static final String SUPPLIER_ID_CLAIM = "supplier_id";

    private final String merchantIdClaim;
    private final Clock clock;

    public CurrentUser(@Value("${dropflow.security.merchant-id-claim:merchant_id}") String merchantIdClaim, Clock clock) {
        this.merchantIdClaim = merchantIdClaim;
        this.clock = clock;
    }

    /** "demo" only when security is switched off (demo without Keycloak). */
    public String username() {
        return token().map(JwtAuthenticationToken::getName).orElse("demo");
    }

    /** The caller's merchant id when it may only see its own tickets; empty for support, admin, or without a token. */
    public Optional<String> merchantScope() {
        return token()
                .filter(token -> token.getAuthorities().stream().noneMatch(a -> STAFF.contains(a.getAuthority())))
                .map(token -> claimOrSubject(token, merchantIdClaim));
    }

    /** Whose notifications the caller receives: its roles, plus its own shop or its own products. */
    public Set<String> recipients() {
        return token().map(token -> {
            Set<String> recipients = new HashSet<>();
            for (GrantedAuthority authority : token.getAuthorities()) {
                String name = String.valueOf(authority.getAuthority());
                if (!name.startsWith("ROLE_")) {
                    continue;
                }
                String role = name.substring("ROLE_".length());
                recipients.add(switch (role) {
                    case Roles.MERCHANT -> Recipient.merchant(claimOrSubject(token, merchantIdClaim));
                    case Roles.SUPPLIER -> Recipient.supplier(claimOrSubject(token, SUPPLIER_ID_CLAIM));
                    default -> Recipient.role(role);
                });
            }
            return recipients;
        }).orElseGet(() -> Set.of(Recipient.role(Roles.ADMIN), Recipient.role(Roles.SUPPORT),
                Recipient.role(Roles.AGENT), Recipient.role(Roles.LOGISTICS)));
    }

    /** Time before the token expires; one hour without a token. */
    public Duration sessionLeft() {
        return token().map(token -> token.getToken().getExpiresAt())
                .map(end -> Duration.between(clock.instant(), end)).orElse(Duration.ofHours(1));
    }

    private static String claimOrSubject(JwtAuthenticationToken token, String claim) {
        String id = token.getToken().getClaimAsString(claim);
        return id != null && !id.isBlank() ? id : token.getToken().getSubject();
    }

    private static Optional<JwtAuthenticationToken> token() {
        return SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token
                ? Optional.of(token) : Optional.empty();
    }
}
