package com.esprit.microservice.order.entity;

import com.esprit.microservice.order.enums.OrderStatus;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

// "order" est un mot reserve en SQL : on nomme la table "orders"
@Entity
@Table(name = "orders",
        uniqueConstraints = @UniqueConstraint(columnNames = {"source", "externalId"}))
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String externalId;   // id de la commande dans la boutique (ex : SHP-99201)
    private String source;       // boutique d'origine (ex : SHOPIFY, MANUAL)
    private String merchantId;   // reference logique vers l'e-commercant (pas de relation JPA)

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status = OrderStatus.PENDING_CALL;

    @Column(precision = 12, scale = 2)
    private BigDecimal totalAmount;   // montant a encaisser a la livraison (COD)

    private String assignedAgentId;   // agent qui a pris la commande dans la file
    private String notes;
    private Instant createdAt;

    // Plusieurs commandes pour un meme client
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id")
    private Customer customer;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ConfirmationAttempt> attempts = new ArrayList<>();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderStatusHistory> history = new ArrayList<>();

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    // Methodes utilitaires : gardent les deux cotes de la relation synchronises
    public void addItem(OrderItem item) {
        items.add(item);
        item.setOrder(this);
    }

    public void addAttempt(ConfirmationAttempt attempt) {
        attempts.add(attempt);
        attempt.setOrder(this);
    }

    public void addHistory(OrderStatusHistory entry) {
        history.add(entry);
        entry.setOrder(this);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getExternalId() { return externalId; }
    public void setExternalId(String externalId) { this.externalId = externalId; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getMerchantId() { return merchantId; }
    public void setMerchantId(String merchantId) { this.merchantId = merchantId; }
    public OrderStatus getStatus() { return status; }
    public void setStatus(OrderStatus status) { this.status = status; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public void setTotalAmount(BigDecimal totalAmount) { this.totalAmount = totalAmount; }
    public String getAssignedAgentId() { return assignedAgentId; }
    public void setAssignedAgentId(String assignedAgentId) { this.assignedAgentId = assignedAgentId; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public Instant getCreatedAt() { return createdAt; }
    public Customer getCustomer() { return customer; }
    public void setCustomer(Customer customer) { this.customer = customer; }
    public List<OrderItem> getItems() { return items; }
    public List<ConfirmationAttempt> getAttempts() { return attempts; }
    public List<OrderStatusHistory> getHistory() { return history; }
}
