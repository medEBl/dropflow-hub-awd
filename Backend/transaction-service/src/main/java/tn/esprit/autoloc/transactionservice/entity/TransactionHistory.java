package tn.esprit.autoloc.transactionservice.entity;

import tn.esprit.autoloc.transactionservice.enums.TransactionHistoryStatus;
import tn.esprit.autoloc.transactionservice.enums.TransactionType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "transaction_history",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_transaction_history_order_type",
                columnNames = {"order_id", "transaction_type", "supplier_id"}
        ),
        indexes = {
                @Index(name = "idx_history_supplier_created", columnList = "supplier_id, created_at"),
                @Index(name = "idx_history_merchant_created", columnList = "merchant_id, created_at"),
                @Index(name = "idx_history_type_status", columnList = "transaction_type, status")
        }
)
public class TransactionHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "supplier_id", length = 64)
    private String supplierId;

    @Column(name = "merchant_id", nullable = false, length = 64)
    private String merchantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false, length = 50)
    private TransactionType transactionType;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "description")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 50)
    private TransactionHistoryStatus status;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public TransactionHistory() {
    }

    public TransactionHistory(
            Long orderId,
            String supplierId,
            String merchantId,
            TransactionType transactionType,
            BigDecimal amount,
            String description,
            TransactionHistoryStatus status) {
        this.orderId = orderId;
        this.supplierId = supplierId;
        this.merchantId = merchantId;
        this.transactionType = transactionType;
        this.amount = amount;
        this.description = description;
        this.status = status;
    }

    @PrePersist
    public void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    public Long getId() {
        return id;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public String getSupplierId() {
        return supplierId;
    }

    public void setSupplierId(String supplierId) {
        this.supplierId = supplierId;
    }

    public String getMerchantId() {
        return merchantId;
    }

    public void setMerchantId(String merchantId) {
        this.merchantId = merchantId;
    }

    public TransactionType getTransactionType() {
        return transactionType;
    }

    public void setTransactionType(TransactionType transactionType) {
        this.transactionType = transactionType;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public TransactionHistoryStatus getStatus() {
        return status;
    }

    public void setStatus(TransactionHistoryStatus status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
