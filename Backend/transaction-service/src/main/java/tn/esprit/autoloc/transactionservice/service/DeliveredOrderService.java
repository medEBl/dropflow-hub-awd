package tn.esprit.autoloc.transactionservice.service;

import feign.FeignException;
import org.springframework.cloud.client.circuitbreaker.CircuitBreaker;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.stereotype.Service;
import tn.esprit.autoloc.transactionservice.client.OrderView;
import tn.esprit.autoloc.transactionservice.client.OrdersClient;
import tn.esprit.autoloc.transactionservice.client.ProductView;
import tn.esprit.autoloc.transactionservice.client.ProductsClient;
import tn.esprit.autoloc.transactionservice.dto.SettlementResponseDTO;
import tn.esprit.autoloc.transactionservice.exception.DependencyUnavailableException;
import tn.esprit.autoloc.transactionservice.exception.OrderAlreadySettledException;
import tn.esprit.autoloc.transactionservice.exception.OrderNotFoundException;
import tn.esprit.autoloc.transactionservice.exception.OrderNotSettleableException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Settles an order from what M4 sends (order id and cash collected): the merchant and the products come from M3,
 * the supplier and the exact wholesale price from M1. Remote calls happen before the database transaction starts.
 */
@Service
public class DeliveredOrderService {

    /** M3 statuses an order can have once its parcel is delivered. */
    private static final Set<String> DELIVERABLE = Set.of("CONFIRMED", "CLOSED");

    private final OrdersClient ordersClient;
    private final ProductsClient productsClient;
    private final SettlementService settlementService;
    private final CircuitBreaker ordersBreaker;
    private final CircuitBreaker productsBreaker;

    public DeliveredOrderService(OrdersClient ordersClient, ProductsClient productsClient,
                                 SettlementService settlementService, CircuitBreakerFactory<?, ?> breakers) {
        this.ordersClient = ordersClient;
        this.productsClient = productsClient;
        this.settlementService = settlementService;
        this.ordersBreaker = breakers.create("commandes-service");
        this.productsBreaker = breakers.create("produits-service");
    }

    public SettlementResponseDTO settle(Long orderId, BigDecimal codCollected, LocalDateTime deliveredAt) {
        if (settlementService.checkSettlementStatus(orderId).isPresent()) {
            throw new OrderAlreadySettledException("Order " + orderId + " is already settled");
        }
        OrderView order = call(ordersBreaker, "M3", () -> ordersClient.findOrder(orderId))
                .orElseThrow(() -> new OrderNotFoundException("Order " + orderId + " does not exist in M3"));
        if (order.status() == null || !DELIVERABLE.contains(order.status())) {
            throw new OrderNotSettleableException("Order " + orderId + " has status " + order.status() + " in M3");
        }
        if (order.items() == null || order.items().isEmpty()) {
            throw new OrderNotSettleableException("Order " + orderId + " has no product");
        }

        Map<String, BigDecimal> shares = new TreeMap<>();
        for (OrderView.Item item : order.items()) {
            ProductView product = call(productsBreaker, "M1", () -> productsClient.findProduct(item.productId()))
                    .orElseThrow(() -> new OrderNotSettleableException(
                            "Product " + item.productId() + " does not exist in M1"));
            if (product.supplierId() == null || product.supplierId().isBlank()) {
                throw new OrderNotSettleableException("Product " + item.productId() + " has no supplier in M1");
            }
            shares.merge(product.supplierId(),
                    wholesalePrice(product, item).multiply(BigDecimal.valueOf(item.quantity())), BigDecimal::add);
        }
        List<SettlementCommand.SupplierShare> suppliers = shares.entrySet().stream()
                .map(share -> new SettlementCommand.SupplierShare(share.getKey(), share.getValue())).toList();
        return settlementService.settle(
                new SettlementCommand(orderId, order.merchantId(), suppliers, codCollected, deliveredAt));
    }

    /** The ordered variant's price. An order without SKU is accepted only when every variant costs the same. */
    private static BigDecimal wholesalePrice(ProductView product, OrderView.Item item) {
        String sku = item.variantSku();
        List<BigDecimal> prices = (product.variants() == null ? List.<ProductView.Variant>of() : product.variants())
                .stream()
                .filter(variant -> sku == null || sku.isBlank() || sku.equalsIgnoreCase(variant.sku()))
                .map(ProductView.Variant::wholesalePrice)
                .toList();
        if (prices.isEmpty() || prices.stream().anyMatch(price ->
                price == null || price.compareTo(prices.get(0)) != 0)) {
            throw new OrderNotSettleableException(
                    "No single wholesale price in M1 for product " + item.productId() + " / " + sku);
        }
        return prices.get(0);
    }

    /** Empty on 404, which is a normal answer and must not open the circuit; anything else means "try later". */
    private static <T> Optional<T> call(CircuitBreaker breaker, String service, Supplier<T> request) {
        return breaker.run(() -> {
            try {
                return Optional.ofNullable(request.get());
            } catch (FeignException.NotFound notFound) {
                return Optional.<T>empty();
            }
        }, failure -> {
            throw new DependencyUnavailableException(service + " is unavailable: " + failure.getMessage());
        });
    }
}
