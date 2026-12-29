package tn.esprit.autoloc.transactionservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import tn.esprit.autoloc.transactionservice.enums.CommissionRuleType;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A rule that has started is never edited: a new one replaces it from its date, so past settlements stay explainable. */
@Entity
@Table(name = "commission_rules")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CommissionRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "rule_type", nullable = false, length = 20)
    private CommissionRuleType type;

    /** 0.1000 = 10% */
    @Column(nullable = false, precision = 5, scale = 4)
    private BigDecimal rate;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    public CommissionRule(CommissionRuleType type, BigDecimal rate, LocalDate validFrom) {
        change(type, rate, validFrom);
    }

    /** Only for a rule that has not started yet (checked by CommissionService). */
    public void change(CommissionRuleType type, BigDecimal rate, LocalDate validFrom) {
        this.type = type;
        this.rate = rate;
        this.validFrom = validFrom;
    }
}
