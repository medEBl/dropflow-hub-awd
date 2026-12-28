package tn.esprit.autoloc.transactionservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** One line of double-entry bookkeeping. The lines of one operation always balance (see LedgerService). */
@Entity
@Table(name = "ledger_entries", indexes = {
        @Index(name = "idx_ledger_order", columnList = "order_id"),
        @Index(name = "idx_ledger_payout", columnList = "payout_id")
})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "payout_id")
    private Long payoutId;

    @Column(nullable = false, length = 80)
    private String account;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal debit;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal credit;

    @Column(name = "posted_at", nullable = false)
    private LocalDateTime postedAt;

    private LedgerEntry(String account, BigDecimal debit, BigDecimal credit) {
        this.account = account;
        this.debit = debit;
        this.credit = credit;
    }

    public static LedgerEntry debit(String account, BigDecimal amount) {
        return new LedgerEntry(account, amount, BigDecimal.ZERO);
    }

    public static LedgerEntry credit(String account, BigDecimal amount) {
        return new LedgerEntry(account, BigDecimal.ZERO, amount);
    }

    public LedgerEntry attachTo(Long orderId, Long payoutId, LocalDateTime postedAt) {
        this.orderId = orderId;
        this.payoutId = payoutId;
        this.postedAt = postedAt;
        return this;
    }
}
