package com.dropflow.echangesservice.integration;

import com.dropflow.echangesservice.client.ProduitsClient;
import com.dropflow.echangesservice.client.dto.StockDeduction;
import com.dropflow.echangesservice.client.dto.StockRestock;
import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.client.circuitbreaker.CircuitBreaker;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.stereotype.Component;

/**
 * Updates M1's stock when an exchange is approved, behind the same circuit breaker as {@link StockChecker}.
 * Both calls carry a reference that M1 remembers, so repeating an approval that failed halfway never counts twice.
 */
@Slf4j
@Component
public class StockMover {

    /** Outcome of a stock call; anything M1 could not confirm is UNAVAILABLE and safe to repeat. */
    public enum Result { DONE, INSUFFICIENT_STOCK, UNAVAILABLE }

    private static final String INSUFFICIENT_STOCK_CODE = "INSUFFICIENT_STOCK";

    private final ProduitsClient produitsClient;
    private final CircuitBreaker circuitBreaker;

    public StockMover(ProduitsClient produitsClient, CircuitBreakerFactory<?, ?> circuitBreakerFactory) {
        this.produitsClient = produitsClient;
        this.circuitBreaker = circuitBreakerFactory.create(StockChecker.BREAKER);
    }

    /** Takes the replacement out of stock. */
    public Result deduct(String productId, String sku, int quantity, String reference) {
        return circuitBreaker.run(() -> {
            try {
                produitsClient.deduct(productId, new StockDeduction(reference, sku, quantity));
                return Result.DONE;
            } catch (FeignException.Conflict refused) {
                if (refused.contentUTF8().contains(INSUFFICIENT_STOCK_CODE)) {
                    return Result.INSUFFICIENT_STOCK;
                }
                throw refused;
            }
        }, failure -> unavailable("deduct", sku, reference, failure));
    }

    /** Puts the returned item back in stock. */
    public Result restock(String productId, String sku, int quantity, String reference) {
        return circuitBreaker.run(() -> {
            try {
                produitsClient.restock(productId, new StockRestock(sku, quantity, reference));
            } catch (FeignException.NotFound unknown) {
                // M1 keeps no stock for this item: nothing to update, and repeating would never help
                log.warn("produits-service does not know {} / {}: returned item of {} not restocked", productId, sku, reference);
            }
            return Result.DONE;
        }, failure -> unavailable("restock", sku, reference, failure));
    }

    private static Result unavailable(String action, String sku, String reference, Throwable failure) {
        log.warn("produits-service could not {} {} for {}: {}", action, sku, reference, failure.toString());
        return Result.UNAVAILABLE;
    }
}
