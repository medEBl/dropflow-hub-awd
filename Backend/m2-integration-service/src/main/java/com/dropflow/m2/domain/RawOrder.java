package com.dropflow.m2.domain;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Webhook de commande tel que reçu : le payload brut est conservé pour audit et rejeu.
 * Sur PostgreSQL la colonne payload est de type JSONB (requêtable : payload ->> 'email').
 * La contrainte unique (shop_id, external_order_id) rend la réception idempotente :
 * une plateforme qui renvoie le même webhook ne crée pas de doublon.
 */
@Entity
@Table(name = "raw_orders",
        uniqueConstraints = @UniqueConstraint(columnNames = {"shop_id", "external_order_id"}),
        indexes = @Index(columnList = "status"))
public class RawOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shop_id")
    private Shop shop;

    @Column(name = "external_order_id", nullable = false)
    private String externalOrderId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RawOrderStatus status = RawOrderStatus.RECEIVED;

    @Column(length = 1000)
    private String failureReason;

    private int attempts;

    private Instant receivedAt;

    private Instant processedAt;

    protected RawOrder() {
    }

    public RawOrder(Shop shop, String externalOrderId, String payload) {
        this.shop = shop;
        this.externalOrderId = externalOrderId;
        this.payload = payload;
        this.receivedAt = Instant.now();
    }

    public void markImported() {
        this.status = RawOrderStatus.IMPORTED;
        this.failureReason = null;
        this.processedAt = Instant.now();
    }

    public void markRejected(String reason) {
        this.status = RawOrderStatus.REJECTED;
        this.failureReason = reason;
        this.processedAt = Instant.now();
    }

    public void markQuarantined(String reason) {
        this.status = RawOrderStatus.QUARANTINED;
        this.failureReason = reason;
        this.processedAt = Instant.now();
    }

    public void incrementAttempts() {
        this.attempts++;
    }

    public UUID getId() { return id; }
    public Shop getShop() { return shop; }
    public String getExternalOrderId() { return externalOrderId; }
    public String getPayload() { return payload; }
    public RawOrderStatus getStatus() { return status; }
    public String getFailureReason() { return failureReason; }
    public int getAttempts() { return attempts; }
    public Instant getReceivedAt() { return receivedAt; }
    public Instant getProcessedAt() { return processedAt; }
}
