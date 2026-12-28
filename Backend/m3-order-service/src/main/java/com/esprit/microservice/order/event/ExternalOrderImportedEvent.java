package com.esprit.microservice.order.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

// Message publie par M2 quand une commande Shopify / WooCommerce est importee (file m3.orders.imported).
// Format exact de M2 : M2Events.ExternalOrderImported (Documentation/contracts/m2-integration-service.md).
// merchantId est envoye par M2 ; il est vide si la boutique n'a pas de marchand : M3 utilise alors shopId.
// Les champs inconnus sont ignores : M2 peut en ajouter sans casser M3.
@JsonIgnoreProperties(ignoreUnknown = true)
public record ExternalOrderImportedEvent(
        String eventId,
        String event,
        String source,                // "M2"
        String importedOrderId,
        String shopId,
        String merchantId,            // facultatif : vide si la boutique M2 n'a pas de marchand
        String platform,              // SHOPIFY, WOOCOMMERCE...
        String externalOrderId,       // id de la commande sur la plateforme (cle anti-doublon avec platform)
        String customerName,
        String customerPhone,
        String customerEmail,
        String shippingAddress,
        String shippingCity,
        String currency,
        BigDecimal totalAmount,
        Boolean cashOnDelivery,
        List<Line> lines,
        Instant timestamp,
        String correlationId) {

    public static final String NAME = "EXTERNAL_ORDER_IMPORTED";

    // Une ligne de la commande : M2 a deja verifie chez M1 que le SKU existe (productId = produit de M1)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Line(String sku, String productId, String supplierId, String title,
                       Integer quantity, BigDecimal unitPrice) {
    }

    // Le marchand de la commande : merchantId si M2 l'envoie, sinon la boutique (shopId)
    public String merchant() {
        return merchantId != null && !merchantId.isBlank() ? merchantId : shopId;
    }
}
