package com.dropflow.logistics.entity;

import jakarta.persistence.*;

/** Une ligne du colis : la variante (SKU) à collecter et sa quantité. Table shipment_item, sans vie propre. */
@Embeddable
public class ShipmentItem {

    @Column(name = "product_id", length = 64)
    private String productId;

    @Column(name = "sku", length = 64)
    private String sku;

    /** null = quantité non transmise par M3 (message sans "items"). */
    @Column(name = "quantity")
    private Integer quantity;

    protected ShipmentItem() {
    }

    public ShipmentItem(String productId, String sku, Integer quantity) {
        this.productId = productId;
        this.sku = sku;
        this.quantity = quantity;
    }

    public String getProductId() { return productId; }
    public String getSku() { return sku; }
    public Integer getQuantity() { return quantity; }
}
