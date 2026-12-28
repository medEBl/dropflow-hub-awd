package com.dropflow.logistics.entity;

import com.dropflow.logistics.enums.*;
import jakarta.persistence.*;

import java.time.Instant;

/** Mission de ramassage chez le fournisseur, créée automatiquement à la réception d'ORDER_CONFIRMED. */
@Entity
@Table(name = "pickup_request")
public class PickupRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Référence logique vers le fournisseur (géré par M1) : aucune clé étrangère inter-service. */
    @Column(name = "supplier_id", length = 64)
    private String supplierId;

    @Column(name = "scheduled_at", nullable = false)
    private Instant scheduledAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PickupStatus status = PickupStatus.TO_COLLECT;

    @Column(name = "collected_at")
    private Instant collectedAt;

    @Column(name = "collected_by", length = 64)
    private String collectedBy;

    @Column(length = 500)
    private String notes;

    /** Côté inverse de la relation 1-1 avec le colis. */
    @OneToOne(mappedBy = "pickup")
    private Shipment shipment;

    protected PickupRequest() {
    }

    public PickupRequest(String supplierId, Instant scheduledAt) {
        this.supplierId = supplierId;
        this.scheduledAt = scheduledAt;
    }

    public Long getId() { return id; }
    public String getSupplierId() { return supplierId; }
    public Instant getScheduledAt() { return scheduledAt; }
    public PickupStatus getStatus() { return status; }
    public void setStatus(PickupStatus status) { this.status = status; }
    public Instant getCollectedAt() { return collectedAt; }
    public void setCollectedAt(Instant collectedAt) { this.collectedAt = collectedAt; }
    public String getCollectedBy() { return collectedBy; }
    public void setCollectedBy(String collectedBy) { this.collectedBy = collectedBy; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public Shipment getShipment() { return shipment; }
    void setShipment(Shipment shipment) { this.shipment = shipment; }
}
