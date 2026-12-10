package com.dropwear.m1.domain;

import java.time.Instant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Enregistrement de déduction de stock pour une commande. Son identifiant est déterministe
 * ({@code ded:productId:sku:orderId}) : l'insertion fait office de verrou d'idempotence, ce qui empêche
 * de déduire deux fois la même commande (retry OpenFeign, rejeu, double clic de l'agent…).
 *
 * <p>États : PENDING (en cours) -&gt; APPLIED (stock modifié) -&gt; REVERSED (commande annulée, stock réintégré).
 */
@Document(collection = "stock_deductions")
@Getter
@Setter
@NoArgsConstructor
public class StockDeduction {

    public enum Status { PENDING, APPLIED, REVERSED }

    public enum Source { RESERVATION, SHARED_STOCK }

    @Id
    private String id;

    @Indexed
    private String orderId;

    private String productId;

    private String variantSku;

    private String merchantId;

    private int quantity;

    private Source source;

    private String reservationId;

    private Status status;

    private Instant createdAt;

    private Instant leaseUntil;

    private Instant appliedAt;

    private Instant reversedAt;
}
