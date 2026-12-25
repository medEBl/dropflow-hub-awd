package com.dropflow.echangesservice.entity;

import com.dropflow.echangesservice.entity.enums.ItemCondition;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/** Physical inspection report of the returned item (one per exchange request). */
@Entity
@Table(name = "return_inspections")
@Getter
@Setter
@NoArgsConstructor
public class ReturnInspection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exchange_request_id", nullable = false, unique = true)
    private ExchangeRequest exchangeRequest;

    @Column(name = "inspector_agent_id", nullable = false, length = 64)
    private String inspectorAgentId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "item_condition", nullable = false, length = 32)
    private ItemCondition itemCondition;

    @Column(name = "restock_eligible", nullable = false)
    private boolean restockEligible;

    @Column(length = 1000)
    private String notes;

    @CreationTimestamp
    @Column(name = "inspected_at", nullable = false, updatable = false)
    private Instant inspectedAt;

    /** A damaged, defective or incomplete item never goes back in stock, even if the inspector ticked the box. */
    public boolean isRestockable() {
        return restockEligible && itemCondition.isIntact();
    }
}
