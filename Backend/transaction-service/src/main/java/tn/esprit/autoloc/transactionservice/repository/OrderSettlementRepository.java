package tn.esprit.autoloc.transactionservice.repository;

import tn.esprit.autoloc.transactionservice.enums.SettlementStatus;
import java.time.LocalDateTime;
import java.util.List;
import tn.esprit.autoloc.transactionservice.entity.OrderSettlement;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface OrderSettlementRepository extends JpaRepository<OrderSettlement, Long> {

    Optional<OrderSettlement> findByOrderId(Long orderId);

    List<OrderSettlement> findByMerchantIdOrderByProcessedAtDesc(String merchantId);

    @Query("""
            select new tn.esprit.autoloc.transactionservice.repository.SettlementTotals(count(s), coalesce(sum(s.sellingPrice), 0),
                coalesce(sum(s.supplierEarning), 0), coalesce(sum(s.platformCommission), 0),
                coalesce(sum(s.merchantEarning), 0))
            from OrderSettlement s
            where s.status = :status and s.processedAt >= :from and s.processedAt < :to
            """)
    SettlementTotals totals(@Param("status") SettlementStatus status, @Param("from") LocalDateTime from,
                            @Param("to") LocalDateTime to);

    boolean existsByOrderId(Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select settlement from OrderSettlement settlement where settlement.orderId = :orderId")
    Optional<OrderSettlement> findLockedByOrderId(@Param("orderId") Long orderId);
}
