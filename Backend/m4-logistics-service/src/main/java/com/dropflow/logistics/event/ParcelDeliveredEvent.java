package com.dropflow.logistics.event;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Événement PUBLIÉ par M4 quand le colis est livré et le COD encaissé (slide 36).
 * Consommé par M5 (calcul de la répartition financière) et M7 (journal).
 */
public record ParcelDeliveredEvent(
        String event,
        Long orderId,
        String trackingNumber,
        BigDecimal codCollected,
        Instant deliveredAt
) {
    public static final String NAME = "PARCEL_DELIVERED";

    public ParcelDeliveredEvent(Long orderId, String trackingNumber, BigDecimal codCollected, Instant deliveredAt) {
        this(NAME, orderId, trackingNumber, codCollected, deliveredAt);
    }
}
