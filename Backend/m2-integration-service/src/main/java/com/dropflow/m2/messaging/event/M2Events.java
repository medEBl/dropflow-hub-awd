package com.dropflow.m2.messaging.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * Événements publiés par M2 sur dropflow.events.topic, au même format plat que ceux de M1
 * (eventId « evt_… », event, source, timestamp UTC, correlationId) : README §3 et §8.6.
 */
public final class M2Events {

    private M2Events() {
    }

    public static final String SOURCE = "M2";
    public static final String WEBHOOK_RECEIVED = "WEBHOOK_RECEIVED";
    public static final String EXTERNAL_ORDER_IMPORTED = "EXTERNAL_ORDER_IMPORTED";
    public static final String WEBHOOK_SYNC_FAILED = "WEBHOOK_SYNC_FAILED";

    public static String newEventId() {
        return "evt_" + UUID.randomUUID().toString().replace("-", "");
    }

    /** Toutes les traces d'un même webhook partagent cette corrélation, jusqu'à M3. */
    public static String correlationOf(UUID rawOrderId) {
        return "cor_" + rawOrderId.toString().replace("-", "");
    }

    static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }

    /** Webhook accepté et stocké ; consommé par M2 lui-même (import asynchrone) et par M7 (journal). */
    public record WebhookReceived(String eventId, String event, String source, String rawOrderId, String shopId,
                                  String platform, String externalOrderId, Instant timestamp, String correlationId) {

        public static WebhookReceived of(UUID rawOrderId, UUID shopId, String platform, String externalOrderId) {
            return new WebhookReceived(newEventId(), WEBHOOK_RECEIVED, SOURCE, rawOrderId.toString(), shopId.toString(),
                    platform, externalOrderId, now(), correlationOf(rawOrderId));
        }
    }

    /**
     * Commande de boutique normalisée et vérifiée auprès de M1 ; consommée par M3 (création de la commande, appel
     * de confirmation). Chaque ligne porte le productId de M1, nécessaire à M3 pour PUT /api/products/{id}/deduct.
     * merchantId : marchand propriétaire de la boutique (claim merchant_id, sinon sub, comme M1) ; null si elle a été connectée sans
     * authentification (profil local), M3 se rabat alors sur shopId.
     */
    public record ExternalOrderImported(String eventId, String event, String source, String importedOrderId,
                                        String shopId, String merchantId, String platform,
                                        String externalOrderId, String customerName,
                                        String customerPhone, String customerEmail, String shippingAddress,
                                        String shippingCity, String currency, BigDecimal totalAmount,
                                        boolean cashOnDelivery, List<Line> lines, Instant timestamp, String correlationId) {

        public record Line(String sku, String productId, String supplierId, String title, int quantity, BigDecimal unitPrice) {
        }
    }

    /** Import refusé (SKU inconnu, inactif, stock insuffisant) ou mis en quarantaine (M1 indisponible) ; alerte pour M7. */
    public record WebhookSyncFailed(String eventId, String event, String source, String rawOrderId, String shopId,
                                    String externalOrderId, String status, String reason, Instant timestamp,
                                    String correlationId) {

        public static WebhookSyncFailed of(UUID rawOrderId, UUID shopId, String externalOrderId, String status, String reason) {
            return new WebhookSyncFailed(newEventId(), WEBHOOK_SYNC_FAILED, SOURCE, rawOrderId.toString(), shopId.toString(),
                    externalOrderId, status, reason, now(), correlationOf(rawOrderId));
        }
    }
}
