package com.dropflow.logistics.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.util.List;

/**
 * Événement CONSOMMÉ : publié par M3 (Commandes) quand l'agent de confirmation valide la commande (m3.md, section 7).
 * Exchange dropflow.events.topic, clé orders.confirmed, file m4.orders.confirmed.
 * M3 envoie orderId en texte ("99") : Jackson le convertit en Long.
 * supplierId est optionnel (M3 ne l'envoie pas aujourd'hui). productId / variantSku : premier article de la commande.
 * items : tous les articles avec leur quantité. Optionnel : sans lui, le colis ne contient que le premier article.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderConfirmedEvent(
        String event,
        Long orderId,
        String merchantId,
        String productId,
        String variantSku,
        String supplierId,
        BigDecimal codAmount,
        List<Item> items
) {
    /** Mêmes noms que les articles d'une commande dans l'API de M3. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Item(String productId, String variantSku, Integer quantity) {
    }
}
