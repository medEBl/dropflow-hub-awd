package com.dropflow.logistics.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Événement CONSOMMÉ : publié par M6 (Échanges) quand un échange est approuvé (m6.md, section 7).
 * Exchange dropflow.events.topic, clé exchange.approved, file m4.exchange.approved
 * => M4 crée le colis de remplacement pour replacementSku (la taille à expédier).
 * orderId est l'identifiant M3 de la commande d'origine, envoyé en texte par M6 (ex. "12").
 * Les autres champs de M6 (occurredAt, returnedSku, restock, itemCondition...) sont ignorés.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ExchangeApprovedEvent(
        String eventType,
        String eventId,
        Long exchangeId,
        String orderId,
        String merchantId,
        String replacementProductId,
        String replacementSku,
        Integer quantity
) {
}
