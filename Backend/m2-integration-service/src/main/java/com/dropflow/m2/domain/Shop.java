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
import jakarta.persistence.Table;

/** Boutique connectée par un e-commerçant. Le secret signe (HMAC-SHA256) chaque webhook envoyé par la plateforme. */
@Entity
@Table(name = "shops")
public class Shop {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Platform platform;

    @Column(nullable = false, unique = true)
    private String domain;

    @Column(nullable = false)
    private String webhookSecret;

    /** sub du JWT Keycloak de l'e-commerçant ; null en profil local sans Keycloak. */
    private String merchantId;

    private boolean active = true;

    private Instant createdAt;

    protected Shop() {
    }

    public Shop(String name, Platform platform, String domain, String webhookSecret, String merchantId) {
        this.name = name;
        this.platform = platform;
        this.domain = domain;
        this.webhookSecret = webhookSecret;
        this.merchantId = merchantId;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public Platform getPlatform() { return platform; }
    public String getDomain() { return domain; }
    public String getWebhookSecret() { return webhookSecret; }
    public String getMerchantId() { return merchantId; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    /** Corriger le nom ou l'adresse ; la plateforme et le secret restent les mêmes. */
    public void rename(String name, String domain) {
        this.name = name;
        this.domain = domain;
    }

    public Instant getCreatedAt() { return createdAt; }
}
