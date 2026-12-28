package com.dropflow.echangesservice.repository;

import com.dropflow.echangesservice.entity.ExchangeRequest;
import com.dropflow.echangesservice.entity.enums.ExchangeStatus;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ExchangeRequestRepository
        extends JpaRepository<ExchangeRequest, Long>, JpaSpecificationExecutor<ExchangeRequest> {

    /** Duplicate guard: is there already an open request for this order line? */
    boolean existsByOrderIdAndProductIdAndStatusIn(String orderId, String productId,
                                                  Collection<ExchangeStatus> statuses);

    /** Loads the inspection in the same query (avoids one extra SELECT per row). */
    @Override
    @EntityGraph(attributePaths = "inspection")
    List<ExchangeRequest> findAll(Specification<ExchangeRequest> spec, Sort sort);

    @EntityGraph(attributePaths = "inspection")
    Optional<ExchangeRequest> findWithInspectionById(Long id);
}
