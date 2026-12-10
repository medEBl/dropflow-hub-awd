package com.dropflow.logistics.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Événement CONSOMMÉ : publié par M6 (Échanges) quand un échange est approuvé.
 * Queue dropflow.exchanges.approved (slide 44) => M4 crée le colis de remplacement.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ExchangeApprovedEvent(
        String event,
        Long exchangeId,
        Long originalOrderId,
        String replacementProductId
) {
}
