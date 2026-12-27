package com.dropwear.m1.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

import com.dropwear.m1.domain.Product;

public interface ProductRepository extends MongoRepository<Product, String> {

    Optional<Product> findByVariantsSku(String sku);

    List<Product> findByVariantsSkuIn(Collection<String> skus);
}
