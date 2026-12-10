package com.dropflow.logistics.event;

import java.time.Instant;

/**
 * Événement PUBLIÉ par M4 à chaque changement d'état du colis (slide 34).
 * Consommé par M7 (journal d'audit) ; M3 peut s'en servir pour suivre / alerter (ex. ANOMALY).
 */
public record ShipmentStatusUpdatedEvent(
        String event,
        String source,
        Long parcelId,
        Long orderId,
        String trackingNumber,
        String status,
        String reason,
        Instant timestamp
) {
    public static final String NAME = "SHIPMENT_STATUS_UPDATED";

    public ShipmentStatusUpdatedEvent(Long parcelId, Long orderId, String trackingNumber, String status, String reason) {
        this(NAME, "M4", parcelId, orderId, trackingNumber, status, reason, Instant.now());
    }
}
