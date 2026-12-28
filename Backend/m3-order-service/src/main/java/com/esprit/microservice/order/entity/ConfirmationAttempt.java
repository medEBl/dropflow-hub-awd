package com.esprit.microservice.order.entity;

import com.esprit.microservice.order.enums.CallOutcome;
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
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "confirmation_attempt")
public class ConfirmationAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String agentId;   // agent de M7/Keycloak : simple identifiant

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CallOutcome outcome;

    private Instant attemptedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private Order order;

    @PrePersist
    void onCreate() {
        this.attemptedAt = Instant.now();
    }

    public ConfirmationAttempt() {
    }

    public ConfirmationAttempt(String agentId, CallOutcome outcome) {
        this.agentId = agentId;
        this.outcome = outcome;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getAgentId() { return agentId; }
    public void setAgentId(String agentId) { this.agentId = agentId; }
    public CallOutcome getOutcome() { return outcome; }
    public void setOutcome(CallOutcome outcome) { this.outcome = outcome; }
    public Instant getAttemptedAt() { return attemptedAt; }
    public Order getOrder() { return order; }
    public void setOrder(Order order) { this.order = order; }
}
