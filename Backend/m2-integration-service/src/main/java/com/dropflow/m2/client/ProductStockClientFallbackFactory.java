package com.dropflow.m2.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

/**
 * Repli du circuit breaker Resilience4j : M1 en panne, lent, jeton refusé, ou circuit OPEN.
 * On ne devine pas le stock : ProductServiceUnavailableException remonte au listener RabbitMQ,
 * qui rejoue le message (3 essais) puis met la commande en quarantaine.
 */
@Component
public class ProductStockClientFallbackFactory implements FallbackFactory<ProductStockClient> {

    private static final Logger log = LoggerFactory.getLogger(ProductStockClientFallbackFactory.class);

    @Override
    public ProductStockClient create(Throwable cause) {
        return sku -> {
            log.warn("event=m1_unavailable sku={} cause={}", sku, cause.toString());
            throw new ProductServiceUnavailableException("m1-product-service indisponible : " + cause.getMessage(), cause);
        };
    }
}
