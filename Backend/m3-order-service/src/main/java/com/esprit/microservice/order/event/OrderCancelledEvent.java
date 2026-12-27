package com.esprit.microservice.order.event;

import java.time.Instant;

// Message publie par M3 quand une commande est annulee (destinataires : M1, M7)
// M1 le lit (file m1.orders.cancelled) et remet en stock tout ce qu'il avait deja deduit pour cet orderId.
// Champs exiges par M1 : eventId, event, source, orderId (texte, la meme valeur que pour /deduct).
public record OrderCancelledEvent(
        String eventId,
        String event,
        String source,
        String orderId,
        String merchantId,
        String productId,       // premier article
        String variantSku,
        String reason,
        Instant timestamp) {

    public static final String NAME = "ORDER_CANCELLED";

    public static OrderCancelledEvent of(String orderId, String merchantId, String productId, String variantSku,
                                         String reason) {
        return new OrderCancelledEvent(OrderConfirmedEvent.newEventId(), NAME, OrderConfirmedEvent.SOURCE,
                orderId, merchantId, productId, variantSku, reason, Instant.now());
    }
}
