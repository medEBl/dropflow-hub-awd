package com.dropflow.logistics.entity;

import com.dropflow.logistics.enums.*;
import com.dropflow.logistics.exception.InvalidStateException;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Entité centrale de M4 : le colis d'une commande (appelé "parcel" dans les URI de l'API).
 * Les transitions d'état sont codées ici (schedulePickup, pack, dispatch, markDelivered...)
 * pour qu'aucun service ne puisse sauter une étape physique.
 */
@Entity
@Table(name = "shipment",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_shipment_tracking", columnNames = "tracking_number"),
                @UniqueConstraint(name = "uk_shipment_source_event", columnNames = "source_event_key")
        })
public class Shipment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Référence logique vers la commande de M3 (pas de jointure inter-service). */
    @Column(name = "order_id", nullable = false)
    private Long orderId;

    /** Renseigné seulement pour un colis de remplacement (événement EXCHANGE_APPROVED de M6). */
    @Column(name = "exchange_id")
    private Long exchangeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ShipmentType type;

    /**
     * Clé d'idempotence : "ORDER-1042" ou "EXCHANGE-19". La contrainte UNIQUE garantit qu'un événement
     * RabbitMQ reçu deux fois ne crée jamais deux colis.
     */
    @Column(name = "source_event_key", nullable = false, length = 64)
    private String sourceEventKey;

    @Column(name = "merchant_id", length = 64)
    private String merchantId;

    @Column(name = "product_id", length = 64)
    private String productId;

    /** SKU (variante, ex. taille) à expédier : variantSku de M3, replacementSku de M6. */
    @Column(name = "sku", length = 64)
    private String sku;

    /** Quantité du premier article (null si M3 ne l'a pas transmise). Le contenu complet est dans items. */
    @Column(name = "quantity")
    private Integer quantity;

    /** Tout le contenu du colis, dans l'ordre de la commande. productId / sku / quantity répètent le premier article. */
    @ElementCollection
    @CollectionTable(name = "shipment_item", joinColumns = @JoinColumn(name = "shipment_id"))
    @OrderColumn(name = "line_no")
    private List<ShipmentItem> items = new ArrayList<>();

    /** Montant à encaisser à la livraison (0 pour un échange). */
    @Column(name = "cod_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal codAmount = BigDecimal.ZERO;

    /** Montant réellement encaissé par le livreur. */
    @Column(name = "cod_collected", precision = 12, scale = 2)
    private BigDecimal codCollected;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ShipmentStatus status = ShipmentStatus.TO_COLLECT;

    /** Numéro de bordereau unique, généré à l'emballage (ex. TN-994812). */
    @Column(name = "tracking_number", length = 20)
    private String trackingNumber;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "packed_at")
    private Instant packedAt;

    @Column(name = "shipped_at")
    private Instant shippedAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    /** 0..* colis pour 1 transporteur. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "carrier_id")
    private Carrier carrier;

    /** 1-1 : la mission de ramassage du colis. */
    @OneToOne(cascade = CascadeType.ALL, optional = false)
    @JoinColumn(name = "pickup_id", nullable = false, unique = true)
    private PickupRequest pickup;

    /** Composition 1-1 : le colis physique n'existe qu'à partir de l'emballage. */
    @OneToOne(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "package_id", unique = true)
    private Package packageInfo;

    /** 0..* contrôles qualité. */
    @OneToMany(mappedBy = "shipment", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("checkedAt ASC")
    private List<QualityCheck> qualityChecks = new ArrayList<>();

    protected Shipment() {
    }

    private Shipment(ShipmentType type, Long orderId, Long exchangeId, String sourceEventKey) {
        this.type = type;
        this.orderId = orderId;
        this.exchangeId = exchangeId;
        this.sourceEventKey = sourceEventKey;
        this.createdAt = Instant.now();
    }

    /** Colis d'une commande confirmée par le call center (M3). */
    public static Shipment forOrder(Long orderId, String merchantId, List<ShipmentItem> items, BigDecimal codAmount) {
        Shipment s = new Shipment(ShipmentType.ORDER, orderId, null, orderEventKey(orderId));
        s.merchantId = merchantId;
        s.setContent(items);
        s.codAmount = codAmount != null ? codAmount : BigDecimal.ZERO;
        return s;
    }

    /** Colis de remplacement suite à un échange approuvé (M6) : rien à encaisser. */
    public static Shipment forExchange(Long exchangeId, Long orderId, String merchantId,
                                       String replacementProductId, String replacementSku, Integer quantity) {
        Shipment s = new Shipment(ShipmentType.EXCHANGE_REPLACEMENT, orderId, exchangeId,
                exchangeEventKey(exchangeId));
        s.merchantId = merchantId;
        s.setContent(List.of(new ShipmentItem(replacementProductId, replacementSku, quantity)));
        return s;
    }

    private void setContent(List<ShipmentItem> content) {
        ShipmentItem first = content.get(0);
        this.productId = first.getProductId();
        this.sku = first.getSku();
        this.quantity = first.getQuantity();
        this.items.addAll(content);
    }

    public static String orderEventKey(Long orderId) { return "ORDER-" + orderId; }

    public static String exchangeEventKey(Long exchangeId) { return "EXCHANGE-" + exchangeId; }

    // ----------------------------------------------------------------- transitions d'état

    /** Crée la mission de ramassage chez le fournisseur (statut TO_COLLECT). */
    public void schedulePickup(String supplierId, Instant scheduledAt) {
        PickupRequest p = new PickupRequest(supplierId, scheduledAt);
        p.setShipment(this);
        this.pickup = p;
        this.status = ShipmentStatus.TO_COLLECT;
    }

    /** L'agent a récupéré le produit chez le fournisseur. */
    public void markCollected(String agentId, String notes) {
        requireStatus(ShipmentStatus.TO_COLLECT, "collect");
        pickup.setStatus(PickupStatus.COLLECTED);
        pickup.setCollectedAt(Instant.now());
        pickup.setCollectedBy(agentId);
        pickup.setNotes(notes);
        this.status = ShipmentStatus.COLLECTED;
    }

    /** Produit indisponible / refusé à la collecte : la commande passe en anomalie (cas alternatif slide 6). */
    public void markAnomaly(String agentId, String reason) {
        requireStatus(ShipmentStatus.TO_COLLECT, "report an anomaly on");
        pickup.setStatus(PickupStatus.FAILED);
        pickup.setCollectedBy(agentId);
        pickup.setNotes(reason);
        this.failureReason = reason;
        this.status = ShipmentStatus.ANOMALY;
    }

    /** Vérification + emballage + bordereau. */
    public void pack(Carrier carrier, Package details, QualityCheck check, String trackingNumber) {
        requireStatus(ShipmentStatus.COLLECTED, "pack");
        addQualityCheck(check);
        this.carrier = carrier;
        this.packageInfo = details;
        this.trackingNumber = trackingNumber;
        this.packedAt = Instant.now();
        this.status = ShipmentStatus.PACKED;
    }

    /** Remise au livreur. */
    public void dispatch() {
        requireStatus(ShipmentStatus.PACKED, "ship");
        this.shippedAt = Instant.now();
        this.status = ShipmentStatus.IN_TRANSIT;
    }

    /** Livraison confirmée et COD encaissé. */
    public void markDelivered(BigDecimal codCollected) {
        requireStatus(ShipmentStatus.IN_TRANSIT, "deliver");
        this.codCollected = codCollected != null ? codCollected : this.codAmount;
        this.deliveredAt = Instant.now();
        this.status = ShipmentStatus.DELIVERED;
    }

    /** Livraison échouée (client absent, refus...) : cas alternatif slide 6. */
    public void markFailed(String reason) {
        requireStatus(ShipmentStatus.IN_TRANSIT, "mark as failed");
        this.failureReason = reason;
        this.status = ShipmentStatus.FAILED;
    }

    private void addQualityCheck(QualityCheck check) {
        check.setShipment(this);
        qualityChecks.add(check);
    }

    private void requireStatus(ShipmentStatus expected, String action) {
        if (status != expected) {
            throw new InvalidStateException("Cannot " + action + " parcel " + id + ": status is " + status
                    + ", expected " + expected);
        }
    }

    // ----------------------------------------------------------------- getters

    public Long getId() { return id; }
    public Long getOrderId() { return orderId; }
    public Long getExchangeId() { return exchangeId; }
    public ShipmentType getType() { return type; }
    public String getSourceEventKey() { return sourceEventKey; }
    public String getMerchantId() { return merchantId; }
    public String getProductId() { return productId; }
    public String getSku() { return sku; }
    public Integer getQuantity() { return quantity; }
    /** Les colis créés avant la table shipment_item n'ont pas de lignes : on renvoie leur unique produit. */
    public List<ShipmentItem> getItems() {
        return items.isEmpty() ? List.of(new ShipmentItem(productId, sku, quantity)) : items;
    }
    public BigDecimal getCodAmount() { return codAmount; }
    public BigDecimal getCodCollected() { return codCollected; }
    public ShipmentStatus getStatus() { return status; }
    public String getTrackingNumber() { return trackingNumber; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getPackedAt() { return packedAt; }
    public Instant getShippedAt() { return shippedAt; }
    public Instant getDeliveredAt() { return deliveredAt; }
    public Carrier getCarrier() { return carrier; }
    public PickupRequest getPickup() { return pickup; }
    public Package getPackage() { return packageInfo; }
    public List<QualityCheck> getQualityChecks() { return qualityChecks; }
}
