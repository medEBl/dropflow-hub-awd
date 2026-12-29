package com.dropflow.m2.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.dropflow.m2.domain.RawOrder;
import com.dropflow.m2.domain.RawOrderStatus;

public interface RawOrderRepository extends JpaRepository<RawOrder, UUID> {

    Optional<RawOrder> findByShopIdAndExternalOrderId(UUID shopId, String externalOrderId);

    boolean existsByShopId(UUID shopId);

    List<RawOrder> findByShopIdOrderByReceivedAtDesc(UUID shopId);

    List<RawOrder> findByShopIdAndStatusOrderByReceivedAtDesc(UUID shopId, RawOrderStatus status);

    List<RawOrder> findByShopIdAndStatus(UUID shopId, RawOrderStatus status);
}
