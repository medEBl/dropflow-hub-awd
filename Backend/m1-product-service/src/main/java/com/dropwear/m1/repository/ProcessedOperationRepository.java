package com.dropwear.m1.repository;

import org.springframework.data.mongodb.repository.MongoRepository;

import com.dropwear.m1.domain.ProcessedOperation;

public interface ProcessedOperationRepository extends MongoRepository<ProcessedOperation, String> {
}
