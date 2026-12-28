package com.dropflow.echangesservice.integration;

import com.dropflow.echangesservice.client.CommandesClient;
import com.dropflow.echangesservice.client.dto.OrderView;
import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.circuitbreaker.CircuitBreaker;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Asks M3 whether an exchange is legitimate, behind the "commandes-service" circuit breaker.
 * A 404 from M3, or a 400 because the id is not a valid M3 id (M3 ids are numbers), is a normal answer (ORDER_NOT_FOUND), caught inside the protected call so it never counts
 * as a failure. Any real failure (connection refused, 5xx, timeout, no instance in Eureka, circuit open)
 * goes to the fallback, which answers UNAVAILABLE instead of throwing.
 */
@Slf4j
@Component
public class OrderVerifier {

    public static final String BREAKER = "commandes-service";

    private final CommandesClient commandesClient;
    private final CircuitBreaker circuitBreaker;
    private final Set<String> eligibleStatuses;

    /**
     * @param eligibleStatuses M3 order statuses that mean "delivered" ({@code dropflow.exchanges.eligible-order-statuses})
     */
    public OrderVerifier(CommandesClient commandesClient, CircuitBreakerFactory<?, ?> circuitBreakerFactory,
                         @Value("${dropflow.exchanges.eligible-order-statuses:CLOSED,DELIVERED}") List<String> eligibleStatuses) {
        this.commandesClient = commandesClient;
        this.circuitBreaker = circuitBreakerFactory.create(BREAKER);
        this.eligibleStatuses = normalize(eligibleStatuses);
        log.info("Orders eligible for an exchange: M3 status in {}", this.eligibleStatuses);
    }

    static Set<String> normalize(List<String> statuses) {
        return statuses.stream().map(st -> st.trim().toUpperCase(Locale.ROOT)).filter(st -> !st.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /** @param returnedSku the variant sent back, or null to read it from the order */
    public OrderAnswer check(String orderId, String productId, String returnedSku, int quantity) {
        return circuitBreaker.run(
                () -> evaluate(fetchOrder(orderId), productId, returnedSku, quantity, eligibleStatuses),
                failure -> {
                    log.warn("commandes-service unavailable for order {}: {}", orderId, failure.toString());
                    return OrderAnswer.refused(OrderCheck.UNAVAILABLE);
                });
    }

    private Optional<OrderView> fetchOrder(String orderId) {
        try {
            return Optional.ofNullable(commandesClient.findOrder(orderId));
        } catch (FeignException.NotFound | FeignException.BadRequest noSuchOrder) {
            return Optional.empty();
        }
    }

    static OrderAnswer evaluate(Optional<OrderView> order, String productId, String returnedSku, int quantity,
                                Set<String> eligibleStatuses) {
        if (order.isEmpty()) {
            return OrderAnswer.refused(OrderCheck.ORDER_NOT_FOUND);
        }
        OrderView o = order.get();
        if (o.status() == null || !eligibleStatuses.contains(o.status().toUpperCase(Locale.ROOT))) {
            return OrderAnswer.refused(OrderCheck.NOT_DELIVERED);
        }
        List<OrderView.Item> items = o.items() == null ? List.of() : o.items().stream()
                .filter(item -> productId.equals(item.productId()))
                .toList();
        if (items.isEmpty()) {
            return OrderAnswer.refused(OrderCheck.PRODUCT_NOT_IN_ORDER);
        }

        Set<String> orderedSkus = items.stream().map(item -> Skus.normalize(item.variantSku()))
                .filter(Objects::nonNull).collect(Collectors.toSet());
        boolean sizesKnown = items.stream().allMatch(item -> Skus.normalize(item.variantSku()) != null);
        String sku = Skus.normalize(returnedSku);
        if (sku == null) {
            if (!sizesKnown || orderedSkus.size() != 1) {
                return OrderAnswer.refused(OrderCheck.SKU_REQUIRED);
            }
            sku = orderedSkus.iterator().next();
        } else if (sizesKnown && !orderedSkus.contains(sku)) {
            return OrderAnswer.refused(OrderCheck.SKU_NOT_IN_ORDER);
        }

        String returned = sku;
        int ordered = items.stream()
                .filter(item -> !sizesKnown || returned.equals(Skus.normalize(item.variantSku())))
                .mapToInt(OrderView.Item::quantity)
                .sum();
        return quantity > ordered ? OrderAnswer.refused(OrderCheck.QUANTITY_EXCEEDED)
                : new OrderAnswer(OrderCheck.VERIFIED, returned);
    }
}
