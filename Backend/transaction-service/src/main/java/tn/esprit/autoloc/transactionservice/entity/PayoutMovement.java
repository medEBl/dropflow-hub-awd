package tn.esprit.autoloc.transactionservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import tn.esprit.autoloc.transactionservice.enums.PayoutMovementType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "payout_movements",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_payout_movement_type",
                columnNames = {"payout_id", "movement_type"}
        )
)
public class PayoutMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payout_id", nullable = false)
    private Long payoutId;

    @Column(name = "merchant_id", nullable = false, length = 64)
    private String merchantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", nullable = false, length = 30)
    private PayoutMovementType movementType;

    @Column(name = "payout_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal payoutAmount;

    @Column(name = "balance_change", nullable = false, precision = 12, scale = 2)
    private BigDecimal balanceChange;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected PayoutMovement() {
    }

    public PayoutMovement(
            Long payoutId,
            String merchantId,
            PayoutMovementType movementType,
            BigDecimal payoutAmount,
            BigDecimal balanceChange) {
        this.payoutId = payoutId;
        this.merchantId = merchantId;
        this.movementType = movementType;
        this.payoutAmount = payoutAmount;
        this.balanceChange = balanceChange;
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

    public Long getPayoutId() {
        return payoutId;
    }

    public String getMerchantId() {
        return merchantId;
    }

    public PayoutMovementType getMovementType() {
        return movementType;
    }

    public BigDecimal getPayoutAmount() {
        return payoutAmount;
    }

    public BigDecimal getBalanceChange() {
        return balanceChange;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
