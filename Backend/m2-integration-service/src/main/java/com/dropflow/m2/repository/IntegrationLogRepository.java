package com.dropflow.m2.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.dropflow.m2.domain.IntegrationLog;

public interface IntegrationLogRepository extends JpaRepository<IntegrationLog, UUID> {

    List<IntegrationLog> findTop100ByOrderByCreatedAtDesc();

    List<IntegrationLog> findTop100ByShopIdOrderByCreatedAtDesc(UUID shopId);

    List<IntegrationLog> findTop100ByShopIdInOrderByCreatedAtDesc(Collection<UUID> shopIds);
}
