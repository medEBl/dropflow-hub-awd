package com.dropflow.logistics.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

/**
 * Événement CONSOMMÉ : publié par M3 (Commandes) quand l'agent de confirmation valide la commande (m3.md, section 7).
 * Exchange dropflow.events.topic, clé orders.confirmed, file m4.orders.confirmed.
 * M3 envoie orderId en texte ("99") : Jackson le convertit en Long.
 * supplierId est optionnel (M3 ne l'envoie pas aujourd'hui). productId / variantSku : premier article de la commande.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderConfirmedEvent(
        String event,
        Long orderId,
        String merchantId,
        String productId,
        String variantSku,
        String supplierId,
        BigDecimal codAmount
) {
}
