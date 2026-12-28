package com.dropflow.echangesservice.security;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * Keycloak realm roles (realm "dropflow") used by M6, and their mapping to Spring authorities.
 * Same rule as M1 and M2: {@code realm_access.roles} → {@code ROLE_<name>}, with the old French names as aliases.
 */
public final class Roles {

    public static final String ADMIN = "ADMIN";
    public static final String MERCHANT = "MERCHANT";
    /** Call-center agent (new role introduced by M6). */
    public static final String AGENT = "AGENT";
    /** Logistics agent who inspects returned items (new role introduced by M6). */
    public static final String LOGISTICS = "LOGISTICS";
    public static final String SUPPORT = "SUPPORT";

    private static final Map<String, String> ALIASES = Map.of("ECOMMERCANT", MERCHANT, "FOURNISSEUR", "SUPPLIER");

    private Roles() {
    }

    /** {@code realm_access} claim → authorities. Unknown roles are kept (they simply match no rule). */
    public static Collection<GrantedAuthority> fromRealmAccess(Map<String, Object> realmAccess) {
        if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }
        Set<String> names = new LinkedHashSet<>();
        for (Object role : roles) {
            String name = String.valueOf(role);
            names.add(name);
            if (ALIASES.containsKey(name)) {
                names.add(ALIASES.get(name));
            }
        }
        return names.stream().map(name -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + name)).toList();
    }
}
