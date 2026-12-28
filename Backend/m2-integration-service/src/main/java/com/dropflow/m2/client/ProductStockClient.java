package com.dropflow.m2.client;

import java.math.BigDecimal;
import java.util.Optional;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Appel synchrone M2 → M1 (Product &amp; Stock Service), résolu par son nom Eureka : aucune URL ni port en dur.
 * M1 (projet m1-product-service) s'enregistre dans Eureka sous « produits-service », comme la route de la Gateway.
 * Contrat de M1 (README §8.1) : GET /api/products/sku/{sku}, jeton client_credentials portant le rôle SERVICE.
 * dismiss404 : un SKU inconnu (404 SKU_NOT_FOUND) donne Optional.empty() — c'est un résultat métier,
 * pas une panne, donc il ne déclenche ni le circuit breaker ni les nouvelles tentatives.
 */
@FeignClient(name = "produits-service", dismiss404 = true,
        configuration = ProductStockClientConfig.class, fallbackFactory = ProductStockClientFallbackFactory.class)
public interface ProductStockClient {

    @GetMapping("/api/products/sku/{sku}")
    Optional<SkuLookup> findBySku(@PathVariable("sku") String sku);

    /** Même forme que ProductDtos.SkuLookupResponse côté M1. */
    record SkuLookup(String productId, String sku, String productName, String supplierId, String productStatus,
                     boolean variantActive, BigDecimal wholesalePrice, String currency, int availableStock) {

        public boolean sellable() {
            return "ACTIVE".equals(productStatus) && variantActive;
        }
    }
}
