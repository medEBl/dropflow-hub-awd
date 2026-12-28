package tn.esprit.autoloc.transactionservice.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.autoloc.transactionservice.entity.PayoutMovement;

import java.util.List;

public interface PayoutMovementRepository extends JpaRepository<PayoutMovement, Long> {

    List<PayoutMovement> findByMerchantIdOrderByCreatedAtDesc(String merchantId);
}
