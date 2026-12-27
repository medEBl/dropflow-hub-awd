package com.dropwear.m1.messaging.event;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * M1 -&gt; M7 : STOCK_LOW_ALERT (échange « dropflow.events.topic », clé de routage « stock.low »).
 *
 * <p>Contrat de la présentation (page 24) : {@code eventId, event, source, productId, remainingSharedStock, timestamp}.
 * Champs additionnels : {@code variantSku}, {@code supplierId}, {@code threshold}, {@code correlationId}
 * (l'alerte est calculée par SKU).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record StockLowAlertEvent(
        String eventId,
        String event,
        String source,
        String productId,
        String variantSku,
        String supplierId,
        int remainingSharedStock,
        int threshold,
        Instant timestamp,
        String correlationId) {

    public static final String NAME = "STOCK_LOW_ALERT";
    public static final String SOURCE = "M1";

    public static StockLowAlertEvent of(String productId, String variantSku, String supplierId,
                                        int remainingSharedStock, int threshold, String correlationId) {
        return new StockLowAlertEvent("evt_" + UUID.randomUUID().toString().replace("-", ""), NAME, SOURCE,
                productId, variantSku, supplierId, remainingSharedStock, threshold,
                Instant.now().truncatedTo(ChronoUnit.SECONDS), correlationId);
    }
}
