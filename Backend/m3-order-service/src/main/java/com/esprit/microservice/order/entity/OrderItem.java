package com.esprit.microservice.order.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "order_item")
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // productId appartient a M1 (autre base) : simple identifiant, pas de @ManyToOne
    private String productId;

    // Variante exacte chez M1 (taille, couleur...) : M1 deduit le stock par SKU
    private String variantSku;
    private int quantity;

    @Column(precision = 12, scale = 2)
    private BigDecimal supplierPrice;

    @Column(precision = 12, scale = 2)
    private BigDecimal sellingPrice;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private Order order;

    public OrderItem() {
    }

    public OrderItem(String productId, String variantSku, int quantity, BigDecimal supplierPrice, BigDecimal sellingPrice) {
        this.productId = productId;
        this.variantSku = variantSku;
        this.quantity = quantity;
        this.supplierPrice = supplierPrice;
        this.sellingPrice = sellingPrice;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getProductId() { return productId; }
    public void setProductId(String productId) { this.productId = productId; }
    public String getVariantSku() { return variantSku; }
    public void setVariantSku(String variantSku) { this.variantSku = variantSku; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public BigDecimal getSupplierPrice() { return supplierPrice; }
    public void setSupplierPrice(BigDecimal supplierPrice) { this.supplierPrice = supplierPrice; }
    public BigDecimal getSellingPrice() { return sellingPrice; }
    public void setSellingPrice(BigDecimal sellingPrice) { this.sellingPrice = sellingPrice; }
    public Order getOrder() { return order; }
    public void setOrder(Order order) { this.order = order; }
}
