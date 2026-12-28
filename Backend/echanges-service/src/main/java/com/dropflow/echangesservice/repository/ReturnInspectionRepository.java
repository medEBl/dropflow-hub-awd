package com.dropflow.echangesservice.repository;

import com.dropflow.echangesservice.entity.ReturnInspection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ReturnInspectionRepository extends JpaRepository<ReturnInspection, Long> {

    Optional<ReturnInspection> findByExchangeRequestId(Long exchangeRequestId);

    boolean existsByExchangeRequestId(Long exchangeRequestId);
}
