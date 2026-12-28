package com.dropflow.echangesservice.entity;

import com.dropflow.echangesservice.entity.enums.ExchangeReason;
import com.dropflow.echangesservice.entity.enums.ExchangeStatus;
import com.dropflow.echangesservice.entity.enums.OrderVerification;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * An after-sales exchange request for a delivered order line.
 * orderId / productId / merchantId reference other services' data: plain IDs, no foreign keys.
 */
@Entity
@Table(name = "exchange_requests", indexes = {
        @Index(name = "idx_exchange_status", columnList = "status"),
        @Index(name = "idx_exchange_order", columnList = "order_id"),
        @Index(name = "idx_exchange_merchant", columnList = "merchant_id")
})
@Getter
@Setter
@NoArgsConstructor
public class ExchangeRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false, length = 64)
    private String orderId;

    @Column(name = "product_id", nullable = false, length = 64)
    private String productId;

    /** Exact variant (M1 SKU) the customer sends back; null until M3 confirms the order. */
    @Column(name = "returned_sku", length = 64)
    private String returnedSku;

    @Column(name = "merchant_id", nullable = false, length = 64)
    private String merchantId;

    /** Merchant or call-center agent who opened the request. */
    @Column(name = "requested_by", nullable = false, length = 64)
    private String requestedBy;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 32)
    private ExchangeReason reason;

    @Column(length = 500)
    private String description;

    @Column(nullable = false)
    private int quantity;

    /** Product (variant) to ship as replacement; defaults to productId. */
    @Column(name = "replacement_product_id", nullable = false, length = 64)
    private String replacementProductId;

    /** Exact variant (M1 SKU) taken out of stock for the customer; set on approval. */
    @Column(name = "replacement_sku", length = 64)
    private String replacementSku;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 32)
    private ExchangeStatus status;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "order_verification", nullable = false, length = 16)
    private OrderVerification orderVerification;

    /** Admin who approved / rejected (or merchant who cancelled). */
    @Column(name = "decided_by", length = 64)
    private String decidedBy;

    @Column(name = "decision_reason", length = 500)
    private String decisionReason;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Optimistic locking: two admins cannot approve the same request concurrently. */
    @Version
    private Long version;

    @OneToOne(mappedBy = "exchangeRequest", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private ReturnInspection inspection;

    /** Keeps both sides of the one-to-one in sync. */
    public void attachInspection(ReturnInspection inspection) {
        inspection.setExchangeRequest(this);
        this.inspection = inspection;
    }
}
