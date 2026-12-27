package com.dropflow.echangesservice.integration;

import com.dropflow.echangesservice.client.ProduitsClient;
import com.dropflow.echangesservice.client.dto.ProductAvailability;
import com.dropflow.echangesservice.client.dto.ProductView;
import com.dropflow.echangesservice.client.dto.SkuView;
import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.client.circuitbreaker.CircuitBreaker;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Asks M1 whether the replacement product is in stock, behind the "produits-service" circuit breaker.
 * M1 counts stock per variant (SKU), so the replacement can be:
 * <ul>
 *   <li>a SKU, for a precise size or colour: the stock of that variant;</li>
 *   <li>an M1 product id ({@code prd_...}): the stock of its best supplied variant, since one variant must cover
 *       the whole quantity. The SKU to ship is known only if the product has a single variant on sale.</li>
 * </ul>
 * An unknown product, or one that is not on sale, is a normal answer (stock 0): it never counts as a failure.
 * Optional.empty() means M1 could not be asked (fallback).
 */
@Slf4j
@Component
public class StockChecker {

    public static final String BREAKER = "produits-service";

    /** M1 generates its product ids as prd_ + 12 characters; anything else is a SKU. */
    private static final String PRODUCT_ID_PREFIX = "prd_";
    private static final String ON_SALE = "ACTIVE";

    private final ProduitsClient produitsClient;
    private final CircuitBreaker circuitBreaker;

    public StockChecker(ProduitsClient produitsClient, CircuitBreakerFactory<?, ?> circuitBreakerFactory) {
        this.produitsClient = produitsClient;
        this.circuitBreaker = circuitBreakerFactory.create(BREAKER);
    }

    public Optional<ProductAvailability> availability(String requested, int quantity) {
        return circuitBreaker.run(
                () -> Optional.of(ask(requested, quantity)),
                failure -> {
                    log.warn("produits-service unavailable for product {}: {}", requested, failure.toString());
                    return Optional.empty();
                });
    }

    private ProductAvailability ask(String requested, int quantity) {
        try {
            return requested.startsWith(PRODUCT_ID_PREFIX)
                    ? of(requested, produitsClient.findProduct(requested), quantity)
                    : of(requested, produitsClient.findSku(requested), quantity);
        } catch (FeignException.NotFound unknown) {
            log.info("produits-service does not know product or SKU {}", requested);
            return new ProductAvailability(requested, null, null, false, 0);
        }
    }

    static ProductAvailability of(String requested, ProductView product, int quantity) {
        List<ProductView.Variant> onSale = !ON_SALE.equals(product.status()) || product.variants() == null
                ? List.of()
                : product.variants().stream().filter(ProductView.Variant::active).toList();
        int stock = onSale.stream().mapToInt(ProductView.Variant::availableStock).max().orElse(0);
        String onlySku = onSale.size() == 1 ? onSale.get(0).sku() : null;
        return new ProductAvailability(requested, product.id(), onlySku, stock >= quantity, stock);
    }

    static ProductAvailability of(String requested, SkuView sku, int quantity) {
        int stock = ON_SALE.equals(sku.productStatus()) && sku.variantActive() ? sku.availableStock() : 0;
        return new ProductAvailability(requested, sku.productId(), sku.sku(), stock >= quantity, stock);
    }
}
