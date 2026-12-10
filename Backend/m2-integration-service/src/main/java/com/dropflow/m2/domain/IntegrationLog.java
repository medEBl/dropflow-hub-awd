package com.dropflow.m2.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** Journal des échanges avec les boutiques, consultable par l'e-commerçant et l'agent technique. */
@Entity
@Table(name = "integration_logs", indexes = @Index(columnList = "shopId"))
public class IntegrationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID shopId;

    private UUID rawOrderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LogType type;

    @Column(length = 1000)
    private String message;

    private Instant createdAt;

    protected IntegrationLog() {
    }

    public IntegrationLog(UUID shopId, UUID rawOrderId, LogType type, String message) {
        this.shopId = shopId;
        this.rawOrderId = rawOrderId;
        this.type = type;
        this.message = message;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public UUID getRawOrderId() { return rawOrderId; }
    public LogType getType() { return type; }
    public String getMessage() { return message; }
    public Instant getCreatedAt() { return createdAt; }
}
