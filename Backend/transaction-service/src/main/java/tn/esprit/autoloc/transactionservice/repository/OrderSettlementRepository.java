package tn.esprit.autoloc.transactionservice.repository;

import tn.esprit.autoloc.transactionservice.entity.OrderSettlement;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface OrderSettlementRepository extends JpaRepository<OrderSettlement, Long> {

    Optional<OrderSettlement> findByOrderId(Long orderId);

    boolean existsByOrderId(Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select settlement from OrderSettlement settlement where settlement.orderId = :orderId")
    Optional<OrderSettlement> findLockedByOrderId(@Param("orderId") Long orderId);
}
