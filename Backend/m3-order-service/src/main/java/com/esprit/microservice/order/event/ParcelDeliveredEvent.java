package com.esprit.microservice.order.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.time.Instant;

// Message publie par M4 quand un colis de commande est livre (cle shipment.delivered, m4.md section 6.3).
// M4 ne l'envoie pas pour un colis de remplacement (echange M6). M5 lit le meme message pour partager l'argent.
@JsonIgnoreProperties(ignoreUnknown = true)
public record ParcelDeliveredEvent(
        String event,
        Long orderId,             // numero de la commande dans M3
        String trackingNumber,
        BigDecimal codCollected,
        Instant deliveredAt) {

    public static final String NAME = "PARCEL_DELIVERED";
}
