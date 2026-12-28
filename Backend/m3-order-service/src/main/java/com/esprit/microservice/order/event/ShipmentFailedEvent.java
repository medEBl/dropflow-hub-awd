package com.esprit.microservice.order.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;

// Message publie par M4 quand une livraison echoue (cle shipment.failed, m4.md section 6.3).
// M4 lui donne le nom SHIPMENT_STATUS_UPDATED avec status = FAILED.
// Attention : M4 l'envoie aussi pour un colis de remplacement (echange M6), avec le numero de la commande d'origine.
@JsonIgnoreProperties(ignoreUnknown = true)
public record ShipmentFailedEvent(
        String event,
        String source,            // "M4"
        Long parcelId,
        Long orderId,             // numero de la commande dans M3
        String trackingNumber,
        String status,
        String reason,            // ex : "Client absent"
        Instant timestamp) {

    public static final String NAME = "SHIPMENT_STATUS_UPDATED";
    public static final String FAILED = "FAILED";
}
