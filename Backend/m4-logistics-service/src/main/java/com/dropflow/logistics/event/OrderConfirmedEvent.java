package com.dropflow.logistics.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

/**
 * Événement CONSOMMÉ : publié par M3 (Commandes) quand l'agent de confirmation valide la commande.
 * Queue dropflow.orders.confirmed (slide 32). supplierId est optionnel : M3 peut l'ajouter au contrat.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderConfirmedEvent(
        String event,
        Long orderId,
        String merchantId,
        String productId,
        String supplierId,
        BigDecimal codAmount
) {
}
