package tn.esprit.autoloc.transactionservice.repository;

import tn.esprit.autoloc.transactionservice.entity.TransactionHistory;
import tn.esprit.autoloc.transactionservice.enums.TransactionHistoryStatus;
import tn.esprit.autoloc.transactionservice.enums.TransactionType;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.math.BigDecimal;

public interface TransactionHistoryRepository extends JpaRepository<TransactionHistory, Long> {

    List<TransactionHistory> findByOrderId(Long orderId);

    List<TransactionHistory> findBySupplierId(String supplierId);

    List<TransactionHistory> findByMerchantId(String merchantId);

    List<TransactionHistory> findByTransactionType(TransactionType transactionType);

    List<TransactionHistory> findByStatus(TransactionHistoryStatus status);

    List<TransactionHistory> findByTransactionTypeAndStatus(
            TransactionType transactionType,
            TransactionHistoryStatus status
    );

    @Query("""
            select coalesce(sum(history.amount), 0)
            from TransactionHistory history
            where history.transactionType = :transactionType
              and history.status = :status
            """)
    BigDecimal sumByTransactionTypeAndStatus(
            @Param("transactionType") TransactionType transactionType,
            @Param("status") TransactionHistoryStatus status
    );

    boolean existsByOrderIdAndTransactionType(Long orderId, TransactionType transactionType);

    List<TransactionHistory> findBySupplierIdOrderByCreatedAtDesc(String supplierId);

    List<TransactionHistory> findByMerchantIdOrderByCreatedAtDesc(String merchantId);
}
