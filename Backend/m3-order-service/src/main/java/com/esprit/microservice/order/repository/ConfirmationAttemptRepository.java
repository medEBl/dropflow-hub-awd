package com.esprit.microservice.order.repository;

import com.esprit.microservice.order.entity.ConfirmationAttempt;
import com.esprit.microservice.order.enums.CallOutcome;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConfirmationAttemptRepository extends JpaRepository<ConfirmationAttempt, Long> {

    // Methode derivee du nom : SELECT COUNT(*) ... WHERE order_id = ? AND outcome = ?
    long countByOrderIdAndOutcome(Long orderId, CallOutcome outcome);
}
