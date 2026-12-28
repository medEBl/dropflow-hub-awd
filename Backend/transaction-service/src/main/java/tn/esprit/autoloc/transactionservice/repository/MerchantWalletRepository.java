package tn.esprit.autoloc.transactionservice.repository;

import tn.esprit.autoloc.transactionservice.entity.MerchantWallet;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Modifying;

import java.util.Optional;

public interface MerchantWalletRepository extends JpaRepository<MerchantWallet, Long> {

    Optional<MerchantWallet> findByMerchantId(String merchantId);

    boolean existsByMerchantId(String merchantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select wallet from MerchantWallet wallet where wallet.merchantId = :merchantId")
    Optional<MerchantWallet> findByMerchantIdForUpdate(@Param("merchantId") String merchantId);

    @Modifying
    @Query(value = """
            insert into merchant_wallets
                (merchant_id, total_earnings, available_balance, created_at, updated_at)
            values (:merchantId, 0, 0, current_timestamp, current_timestamp)
            on conflict (merchant_id) do nothing
            """, nativeQuery = true)
    int createIfAbsent(@Param("merchantId") String merchantId);
}
