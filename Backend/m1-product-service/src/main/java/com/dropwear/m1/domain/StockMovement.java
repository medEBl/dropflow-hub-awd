package com.dropwear.m1.domain;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/** Journal (append-only) des mouvements de stock : chaque modification de compteur est tracée. */
@Document(collection = "stock_movements")
@CompoundIndex(name = "product_sku_createdAt", def = "{'productId': 1, 'variantSku': 1, 'createdAt': -1}")
@Getter
@Setter
@NoArgsConstructor
public class StockMovement {

    @Id
    private String id;

    private String productId;

    private String variantSku;

    private MovementType type;

    /** Quantité positive concernée par le mouvement. */
    private int quantity;

    private String reservationId;

    /** Référence métier : orderId, returnId, motif… */
    private String referenceId;

    private String merchantId;

    /** Identité (sub JWT) à l'origine du mouvement, ou « system » (tâche planifiée / consommateur). */
    private String actor;

    private Instant createdAt;
}
