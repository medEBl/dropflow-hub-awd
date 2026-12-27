package com.esprit.microservice.order.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

// Message publie par M3 quand une commande est confirmee (destinataires : M4 livraison, M7 notifications)
// Format de l'equipe (comme M1 et M2) : eventId, event, source, ... , timestamp
// orderId est du texte : la meme valeur que celle envoyee a M1 pour la deduction du stock
public record OrderConfirmedEvent(
        String eventId,
        String event,
        String source,
        String orderId,
        String merchantId,
        String productId,       // premier article (champ de la spec)
        String variantSku,
        BigDecimal codAmount,   // montant a encaisser a la livraison = total de la commande
        Instant timestamp) {

    public static final String NAME = "ORDER_CONFIRMED";
    public static final String SOURCE = "M3";

    public static OrderConfirmedEvent of(String orderId, String merchantId, String productId, String variantSku,
                                         BigDecimal codAmount) {
        return new OrderConfirmedEvent(newEventId(), NAME, SOURCE, orderId, merchantId, productId, variantSku,
                codAmount, Instant.now());
    }

    static String newEventId() {
        return "evt_" + UUID.randomUUID().toString().replace("-", "");
    }
}
