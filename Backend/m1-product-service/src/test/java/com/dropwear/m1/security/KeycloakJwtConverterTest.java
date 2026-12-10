package com.dropwear.m1.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import com.dropwear.m1.config.M1Properties;

class KeycloakJwtConverterTest {

    private static Jwt.Builder jwt() {
        return Jwt.withTokenValue("token").header("alg", "none").subject("user-1");
    }

    private static List<String> authorities(Jwt jwt) {
        return new KeycloakJwtConverter().convert(jwt).getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
    }

    @Test
    void mapsRealmRolesToSpringRoles() {
        Jwt token = jwt().claim("realm_access", Map.of("roles", List.of("ADMIN", "SERVICE"))).build();
        assertThat(authorities(token)).containsExactlyInAnyOrder("ROLE_ADMIN", "ROLE_SERVICE");
    }

    @Test
    void aliasesFrenchRolesOfExistingRealmsToOfficialDeckRoles() {
        Jwt token = jwt().claim("realm_access", Map.of("roles", List.of("FOURNISSEUR", "ECOMMERCANT"))).build();
        assertThat(authorities(token)).contains("ROLE_FOURNISSEUR", "ROLE_SUPPLIER", "ROLE_ECOMMERCANT", "ROLE_MERCHANT");
    }

    @Test
    void tokenWithoutRolesHasNoAuthority() {
        assertThat(authorities(jwt().claim("scope", "openid").build())).isEmpty();
    }

    @Test
    void actorIdentityComesFromTheTokenNeverFromTheRequest() {
        ActorResolver resolver = new ActorResolver(new M1Properties());

        Jwt withClaims = jwt().subject("kc-uuid").claim("supplier_id", "sup_7").claim("merchant_id", "merch_42")
                .claim("realm_access", Map.of("roles", List.of("SUPPLIER"))).build();
        Actor actor = resolver.resolve(new KeycloakJwtConverter().convert(withClaims));
        assertThat(actor.supplierId()).isEqualTo("sup_7");
        assertThat(actor.merchantId()).isEqualTo("merch_42");
        assertThat(actor.isSupplier()).isTrue();
        assertThat(actor.isPrivileged()).isFalse();

        Jwt withoutClaims = jwt().subject("kc-uuid").claim("realm_access", Map.of("roles", List.of("MERCHANT"))).build();
        Actor fallback = resolver.resolve(new JwtAuthenticationToken(withoutClaims, new KeycloakJwtConverter().convert(withoutClaims).getAuthorities()));
        assertThat(fallback.supplierId()).isEqualTo("kc-uuid");
        assertThat(fallback.merchantId()).isEqualTo("kc-uuid");
        assertThat(fallback.isMerchant()).isTrue();
    }
}
