package com.esprit.microservice.order.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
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
        String productId,       // premier article (champ de la spec, garde pour ne casser personne)
        String variantSku,
        BigDecimal codAmount,   // montant a encaisser a la livraison = total de la commande
        List<Item> items,       // tous les articles avec leur quantite : le contenu du colis de M4
        Instant timestamp) {

    public static final String NAME = "ORDER_CONFIRMED";
    public static final String SOURCE = "M3";

    // Format demande par M4 (m4.md, section 6.1) : memes noms que les articles de GET /api/orders/{id}
    public record Item(String productId, String variantSku, Integer quantity) {
    }

    public static OrderConfirmedEvent of(String orderId, String merchantId, String productId, String variantSku,
                                         BigDecimal codAmount, List<Item> items) {
        return new OrderConfirmedEvent(newEventId(), NAME, SOURCE, orderId, merchantId, productId, variantSku,
                codAmount, items, Instant.now());
    }

    static String newEventId() {
        return "evt_" + UUID.randomUUID().toString().replace("-", "");
    }
}
