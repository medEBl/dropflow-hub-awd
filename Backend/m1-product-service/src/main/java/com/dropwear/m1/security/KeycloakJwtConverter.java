package com.dropwear.m1.security;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Transforme le claim Keycloak « realm_access.roles » en autorités Spring « ROLE_* ».
 *
 * <p>Les rôles français historiques des realms du dépôt sont aliasés vers les rôles officiels de la présentation
 * (FOURNISSEUR -&gt; SUPPLIER, ECOMMERCANT -&gt; MERCHANT) : les deux realms (dropwear / dropflow) fonctionnent.
 */
public class KeycloakJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private static final Map<String, String> ALIASES = Map.of(
            "FOURNISSEUR", "SUPPLIER",
            "ECOMMERCANT", "MERCHANT");

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        return new JwtAuthenticationToken(jwt, extractRealmRoles(jwt), jwt.getSubject());
    }

    public static Collection<GrantedAuthority> extractRealmRoles(Jwt jwt) {
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }
        Set<String> names = new LinkedHashSet<>();
        for (Object role : roles) {
            String name = String.valueOf(role);
            names.add(name);
            String alias = ALIASES.get(name);
            if (alias != null) {
                names.add(alias);
            }
        }
        return names.stream().map(n -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + n)).toList();
    }
}
