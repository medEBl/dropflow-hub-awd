package com.dropwear.m1.domain;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Réservation de stock d'un marchand sur un SKU, avec date d'expiration.
 *
 * <p>Quantités : {@code reservedQty = consumedQty + releasedQty + remainingQty}. {@code remainingQty} est la part
 * encore verrouillée dans {@code reservedStock} du SKU. Les transitions de statut sont des opérations atomiques
 * conditionnelles (ACTIVE -&gt; CONSUMED | CANCELLED | EXPIRED) : une seule transition peut gagner.
 *
 * <p>{@code merchantId} et {@code supplierId} sont des références logiques (pas de jointure inter-services).
 */
@Document(collection = "stock_reservations")
@CompoundIndexes({
        @CompoundIndex(name = "status_expiresAt", def = "{'status': 1, 'expiresAt': 1}"),
        @CompoundIndex(name = "merchant_status", def = "{'merchantId': 1, 'status': 1}"),
        @CompoundIndex(name = "product_sku", def = "{'productId': 1, 'variantSku': 1}")
})
@Getter
@Setter
@NoArgsConstructor
public class StockReservation {

    @Id
    private String id;

    private String productId;

    private String variantSku;

    private String supplierId;

    private String merchantId;

    private int reservedQty;

    private int consumedQty;

    private int releasedQty;

    private int remainingQty;

    private ReservationStatus status;

    private Instant createdAt;

    private Instant updatedAt;

    private Instant expiresAt;

    /** Date de passage dans un statut terminal (CONSUMED, CANCELLED, EXPIRED). */
    private Instant closedAt;
}
