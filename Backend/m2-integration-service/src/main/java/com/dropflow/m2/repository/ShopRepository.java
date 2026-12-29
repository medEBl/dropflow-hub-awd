package com.dropflow.m2.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.dropflow.m2.domain.Shop;

public interface ShopRepository extends JpaRepository<Shop, UUID> {

    boolean existsByDomainIgnoreCase(String domain);

    boolean existsByDomainIgnoreCaseAndIdNot(String domain, UUID id);

    List<Shop> findByMerchantId(String merchantId);
}
