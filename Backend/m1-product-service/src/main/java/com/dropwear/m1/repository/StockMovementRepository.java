package com.dropwear.m1.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import com.dropwear.m1.domain.StockMovement;

public interface StockMovementRepository extends MongoRepository<StockMovement, String> {

    Page<StockMovement> findByProductId(String productId, Pageable pageable);

    Page<StockMovement> findByProductIdAndVariantSku(String productId, String variantSku, Pageable pageable);
}
