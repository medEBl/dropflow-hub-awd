package com.dropflow.support;

import com.dropflow.support.security.Roles;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

/** The same tokens as the test users of the team's Keycloak realm. */
public final class TestTokens {

    public static final RequestPostProcessor ADMIN = user("admin1", "ADMIN", null);
    public static final RequestPostProcessor SUPPORT = user("support1", "SUPPORT", null);
    public static final RequestPostProcessor MERCHANT_1 = user("merchant1", "MERCHANT", "mrc_007");
    public static final RequestPostProcessor MERCHANT_2 = user("merchant2", "MERCHANT", "mrc_008");
    public static final RequestPostProcessor AGENT = user("agent1", "AGENT", null);
    public static final RequestPostProcessor LOGISTICS = user("logistic1", "LOGISTICS", null);

    private TestTokens() {
    }

    private static RequestPostProcessor user(String username, String role, String merchantId) {
        Map<String, Object> realmAccess = Map.of("roles", List.of(role, "offline_access"));
        Jwt.Builder jwt = Jwt.withTokenValue("test").header("alg", "none").subject("sub-" + username)
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(3600))
                .claim("preferred_username", username).claim("realm_access", realmAccess);
        if (merchantId != null) {
            jwt.claim("merchant_id", merchantId);
        }
        return authentication(new JwtAuthenticationToken(jwt.build(), Roles.fromRealmAccess(realmAccess), username));
    }
}
