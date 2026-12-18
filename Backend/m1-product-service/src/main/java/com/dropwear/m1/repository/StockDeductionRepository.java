package com.dropwear.m1.repository;

import java.util.List;

import org.springframework.data.mongodb.repository.MongoRepository;

import com.dropwear.m1.domain.StockDeduction;

public interface StockDeductionRepository extends MongoRepository<StockDeduction, String> {

    List<StockDeduction> findByOrderIdAndStatus(String orderId, StockDeduction.Status status);
}
