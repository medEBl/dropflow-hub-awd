package com.dropflow.m2.domain;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class ImportedOrderLine {

    @Column(nullable = false)
    private String sku;

    /** Identifiant du produit dans M1 (« prd_… »). */
    private String productId;

    private String supplierId;

    private String title;

    private int quantity;

    @Column(precision = 12, scale = 3)
    private BigDecimal unitPrice;

    protected ImportedOrderLine() {
    }

    public ImportedOrderLine(String sku, CatalogMatch match, String title, int quantity, BigDecimal unitPrice) {
        this.sku = sku;
        this.productId = match == null ? null : match.productId();
        this.supplierId = match == null ? null : match.supplierId();
        this.title = title;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
    }

    public String getSku() { return sku; }
    public String getProductId() { return productId; }
    public String getSupplierId() { return supplierId; }
    public String getTitle() { return title; }
    public int getQuantity() { return quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
}
