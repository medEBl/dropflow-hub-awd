package com.dropflow.logistics.entity;

import com.dropflow.logistics.enums.*;
import jakarta.persistence.*;

import java.time.Instant;

/** Contrôle qualité réalisé au dépôt (0..* par colis : un nouveau contrôle à chaque vérification). */
@Entity
@Table(name = "quality_check")
public class QualityCheck {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CheckResult result;

    @Column(length = 500)
    private String notes;

    /** Identifiant de l'agent logistique (porté par le JWT Keycloak plus tard). */
    @Column(name = "checked_by", nullable = false, length = 64)
    private String checkedBy;

    @Column(name = "checked_at", nullable = false)
    private Instant checkedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shipment_id", nullable = false)
    private Shipment shipment;

    protected QualityCheck() {
    }

    public QualityCheck(CheckResult result, String notes, String checkedBy, Instant checkedAt) {
        this.result = result;
        this.notes = notes;
        this.checkedBy = checkedBy;
        this.checkedAt = checkedAt;
    }

    public Long getId() { return id; }
    public CheckResult getResult() { return result; }
    public String getNotes() { return notes; }
    public String getCheckedBy() { return checkedBy; }
    public Instant getCheckedAt() { return checkedAt; }
    void setShipment(Shipment shipment) { this.shipment = shipment; }
}
