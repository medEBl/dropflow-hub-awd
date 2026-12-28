package com.dropflow.m2.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

/**
 * Commande normalisée au format interne DropFlow, identique quelle que soit la plateforme d'origine.
 * Son id est celui du RawOrder d'origine : un webhook donne au plus une commande normalisée.
 */
@Entity
@Table(name = "imported_orders")
public class ImportedOrder {

    @Id
    private UUID id;

    @Column(nullable = false)
    private UUID shopId;

    @Column(nullable = false)
    private String externalOrderId;

    private String customerName;
    private String customerPhone;
    private String customerEmail;
    private String shippingAddress;
    private String shippingCity;
    private String currency;

    @Column(precision = 12, scale = 3)
    private BigDecimal totalAmount;

    private boolean cashOnDelivery;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "imported_order_lines", joinColumns = @JoinColumn(name = "order_id"))
    private List<ImportedOrderLine> lines = new ArrayList<>();

    private Instant importedAt;

    protected ImportedOrder() {
    }

    public ImportedOrder(UUID rawOrderId, UUID shopId, NormalizedOrder order, Map<String, CatalogMatch> catalog) {
        this.id = rawOrderId;
        this.shopId = shopId;
        this.externalOrderId = order.externalOrderId();
        this.customerName = order.customerName();
        this.customerPhone = order.customerPhone();
        this.customerEmail = order.customerEmail();
        this.shippingAddress = order.shippingAddress();
        this.shippingCity = order.shippingCity();
        this.currency = order.currency();
        this.totalAmount = order.totalAmount();
        this.cashOnDelivery = order.cashOnDelivery();
        order.lines().forEach(l -> lines.add(new ImportedOrderLine(l.sku(), catalog.get(l.sku()), l.title(), l.quantity(), l.unitPrice())));
        this.importedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getShopId() { return shopId; }
    public String getExternalOrderId() { return externalOrderId; }
    public String getCustomerName() { return customerName; }
    public String getCustomerPhone() { return customerPhone; }
    public String getCustomerEmail() { return customerEmail; }
    public String getShippingAddress() { return shippingAddress; }
    public String getShippingCity() { return shippingCity; }
    public String getCurrency() { return currency; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public boolean isCashOnDelivery() { return cashOnDelivery; }
    public List<ImportedOrderLine> getLines() { return lines; }
    public Instant getImportedAt() { return importedAt; }
}
