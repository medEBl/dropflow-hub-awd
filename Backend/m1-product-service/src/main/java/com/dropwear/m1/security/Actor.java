package com.dropwear.m1.security;

import java.util.Set;

/**
 * Identité de l'appelant telle que dérivée du JWT Keycloak.
 *
 * @param subject    claim « sub » (ou « system » pour les traitements internes : consommateurs, tâche planifiée)
 * @param supplierId identifiant logique fournisseur (claim supplier_id, sinon sub)
 * @param merchantId identifiant logique marchand (claim merchant_id, sinon sub)
 * @param roles      rôles sans préfixe ROLE_ (ADMIN, SUPPLIER, MERCHANT, SERVICE…)
 */
public record Actor(String subject, String supplierId, String merchantId, Set<String> roles) {

    public static final String SYSTEM_SUBJECT = "system";

    public static Actor system() {
        return new Actor(SYSTEM_SUBJECT, SYSTEM_SUBJECT, SYSTEM_SUBJECT, Set.of("SERVICE"));
    }

    public boolean isAdmin() {
        return roles.contains("ADMIN");
    }

    public boolean isService() {
        return roles.contains("SERVICE");
    }

    public boolean isSupplier() {
        return roles.contains("SUPPLIER");
    }

    public boolean isMerchant() {
        return roles.contains("MERCHANT");
    }

    /** Admin et services internes de confiance : ils agissent pour le compte d'un fournisseur / marchand explicite. */
    public boolean isPrivileged() {
        return isAdmin() || isService();
    }
}
