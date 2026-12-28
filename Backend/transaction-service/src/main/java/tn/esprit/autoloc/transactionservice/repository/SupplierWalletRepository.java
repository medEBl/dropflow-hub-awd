package tn.esprit.autoloc.transactionservice.repository;

import tn.esprit.autoloc.transactionservice.entity.SupplierWallet;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Modifying;

import java.util.Optional;

public interface SupplierWalletRepository extends JpaRepository<SupplierWallet, Long> {

    Optional<SupplierWallet> findBySupplierId(String supplierId);

    boolean existsBySupplierId(String supplierId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select wallet from SupplierWallet wallet where wallet.supplierId = :supplierId")
    Optional<SupplierWallet> findBySupplierIdForUpdate(@Param("supplierId") String supplierId);

    @Modifying
    @Query(value = """
            insert into supplier_wallets
                (supplier_id, total_earnings, available_balance, created_at, updated_at)
            values (:supplierId, 0, 0, current_timestamp, current_timestamp)
            on conflict (supplier_id) do nothing
            """, nativeQuery = true)
    int createIfAbsent(@Param("supplierId") String supplierId);
}
