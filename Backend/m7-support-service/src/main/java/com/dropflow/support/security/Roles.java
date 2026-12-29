package com.dropflow.support.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Keycloak realm roles (realm "dropflow") used by M7: {@code realm_access.roles} → {@code ROLE_<name>}, like M1, M2 and M6. */
public final class Roles {

    public static final String ADMIN = "ADMIN";
    public static final String MERCHANT = "MERCHANT";
    /** "Agent technique / marketing" of the design: answers the tickets. */
    public static final String SUPPORT = "SUPPORT";

    /** Receive notifications only. */
    public static final String AGENT = "AGENT";
    public static final String LOGISTICS = "LOGISTICS";
    public static final String SUPPLIER = "SUPPLIER";

    private Roles() {
    }

    public static Collection<GrantedAuthority> fromRealmAccess(Map<String, Object> realmAccess) {
        if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }
        return roles.stream().map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role)).toList();
    }
}
