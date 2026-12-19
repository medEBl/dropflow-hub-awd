package com.esprit.microservice.order.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;

// Message publie par M2 quand une commande externe (Shopify...) est importee.
// Champs de la spec : event, merchantId, productId, clientName, clientPhone, codAmount.
// Champs ajoutes (a valider avec M2, facultatifs) : externalId, source, quantity, clientAddress, clientCity.
// variantSku est obligatoire : sans lui, M1 ne peut pas deduire le stock a la confirmation.
// Les champs inconnus sont ignores : M2 peut en ajouter sans casser M3.
@JsonIgnoreProperties(ignoreUnknown = true)
public record ExternalOrderImportedEvent(
        String event,
        String externalId,
        String source,
        String merchantId,
        String productId,
        String variantSku,          // SKU de la variante chez M1 (necessaire pour deduire le stock)
        Integer quantity,
        String clientName,
        String clientPhone,
        String clientAddress,
        String clientCity,
        BigDecimal codAmount) {

    public static final String NAME = "EXTERNAL_ORDER_IMPORTED";
}
