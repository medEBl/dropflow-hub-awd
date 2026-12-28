package tn.esprit.autoloc.transactionservice.repository;

import tn.esprit.autoloc.transactionservice.entity.Payout;
import tn.esprit.autoloc.transactionservice.enums.PayoutStatus;
import tn.esprit.autoloc.transactionservice.enums.WalletType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PayoutRepository extends JpaRepository<Payout, Long> {

    List<Payout> findByOwnerIdAndWalletType(String ownerId, WalletType walletType);

    List<Payout> findByStatus(PayoutStatus status);

    List<Payout> findByOwnerIdAndWalletTypeAndStatus(
            String ownerId,
            WalletType walletType,
            PayoutStatus status
    );

    Optional<Payout> findByIdempotencyKey(String idempotencyKey);

    List<Payout> findByOwnerIdAndWalletTypeOrderByRequestedAtDesc(String ownerId, WalletType walletType);

    @Query("""
            select payout from Payout payout
            where payout.walletType = :walletType
              and (cast(:ownerId as string) is null or payout.ownerId = :ownerId)
              and (:status is null or payout.status = :status)
            order by payout.requestedAt desc
            """)
    List<Payout> search(@Param("walletType") WalletType walletType, @Param("ownerId") String ownerId,
                        @Param("status") PayoutStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select payout from Payout payout where payout.id = :payoutId")
    Optional<Payout> findByIdForUpdate(@Param("payoutId") Long payoutId);
}
