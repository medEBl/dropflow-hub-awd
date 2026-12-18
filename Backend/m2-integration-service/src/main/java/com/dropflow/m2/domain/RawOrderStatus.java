package com.dropflow.m2.domain;

/**
 * Cycle de vie d'un webhook de commande.
 * RECEIVED → IMPORTED (SKU vérifiés par M1, EXTERNAL_ORDER_IMPORTED publié)
 * RECEIVED → REJECTED (SKU inconnu ou stock insuffisant, pas de nouvel essai)
 * RECEIVED → QUARANTINED (M1 indisponible après 3 essais, rejouable par /sync)
 */
public enum RawOrderStatus {
    RECEIVED,
    IMPORTED,
    REJECTED,
    QUARANTINED
}
