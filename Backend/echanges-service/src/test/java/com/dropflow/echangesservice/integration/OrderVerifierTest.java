package com.dropflow.echangesservice.integration;

import com.dropflow.echangesservice.client.dto.OrderView;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The rules applied to M3's answer (the HTTP call and fallback are covered by MockServicesIntegrationTest). */
class OrderVerifierTest {

    private static final Set<String> ELIGIBLE = Set.of("CLOSED", "DELIVERED");

    private static Optional<OrderView> order(String status, OrderView.Item... items) {
        return Optional.of(new OrderView("ord_1", status, List.of(items)));
    }

    private static OrderView.Item item(String productId, String sku, int quantity) {
        return new OrderView.Item(productId, sku, quantity);
    }

    private static OrderAnswer returning(String sku, int quantity, OrderView.Item... items) {
        return OrderVerifier.evaluate(order("CLOSED", items), "prd_1", sku, quantity, ELIGIBLE);
    }

    @Test
    void returnedSizeIsReadFromTheOrder() {
        assertThat(returning(null, 1, item("prd_1", "tee-m", 2), item("prd_2", "HAT", 1)))
                .isEqualTo(new OrderAnswer(OrderCheck.VERIFIED, "TEE-M"));
    }

    @Test
    void severalSizesOrderedMeansTheAgentMustSayWhich() {
        OrderView.Item m = item("prd_1", "TEE-M", 1);
        OrderView.Item l = item("prd_1", "TEE-L", 3);

        assertThat(returning(null, 1, m, l).check()).isEqualTo(OrderCheck.SKU_REQUIRED);
        assertThat(returning(" tee-l ", 3, m, l)).isEqualTo(new OrderAnswer(OrderCheck.VERIFIED, "TEE-L"));
        assertThat(returning("TEE-XL", 1, m, l).check()).isEqualTo(OrderCheck.SKU_NOT_IN_ORDER);
        // 4 units of the product in total, but only 1 in this size
        assertThat(returning("TEE-M", 2, m, l).check()).isEqualTo(OrderCheck.QUANTITY_EXCEEDED);
    }

    @Test
    void oldOrderWithoutSizesTrustsTheAgent() {
        assertThat(returning(null, 1, item("prd_1", null, 1)).check()).isEqualTo(OrderCheck.SKU_REQUIRED);
        assertThat(returning("TEE-M", 1, item("prd_1", null, 1))).isEqualTo(new OrderAnswer(OrderCheck.VERIFIED, "TEE-M"));
    }

    @Test
    void deliveredOrderContainingTheProductIsVerified() {
        assertThat(OrderVerifier.evaluate(order("CLOSED", item("prd_1", "TEE-M", 2)), "prd_1", null, 2, ELIGIBLE).check())
                .isEqualTo(OrderCheck.VERIFIED);
    }

    @Test
    void statusIsCaseInsensitiveAndLinesOfTheSameProductAddUp() {
        Optional<OrderView> o = order("closed", item("prd_1", "TEE-M", 1), item("prd_1", "TEE-M", 1));
        assertThat(OrderVerifier.evaluate(o, "prd_1", null, 2, ELIGIBLE).check()).isEqualTo(OrderCheck.VERIFIED);
    }

    @Test
    void missingOrder() {
        assertThat(OrderVerifier.evaluate(Optional.empty(), "prd_1", null, 1, ELIGIBLE).check()).isEqualTo(OrderCheck.ORDER_NOT_FOUND);
    }

    @Test
    void notDeliveredYet() {
        assertThat(OrderVerifier.evaluate(order("CONFIRMED", item("prd_1", "TEE-M", 1)), "prd_1", null, 1, ELIGIBLE).check())
                .isEqualTo(OrderCheck.NOT_DELIVERED);
    }

    @Test
    void productNotInOrder() {
        assertThat(OrderVerifier.evaluate(order("CLOSED", item("prd_2", "TEE-M", 1)), "prd_1", null, 1, ELIGIBLE).check())
                .isEqualTo(OrderCheck.PRODUCT_NOT_IN_ORDER);
        assertThat(OrderVerifier.evaluate(Optional.of(new OrderView("ord_1", "DELIVERED", null)), "prd_1", null, 1, ELIGIBLE).check())
                .isEqualTo(OrderCheck.PRODUCT_NOT_IN_ORDER);
    }

    @Test
    void moreThanOrdered() {
        assertThat(OrderVerifier.evaluate(order("CLOSED", item("prd_1", "TEE-M", 1)), "prd_1", null, 2, ELIGIBLE).check())
                .isEqualTo(OrderCheck.QUANTITY_EXCEEDED);
    }

    @Test
    void m3DeliveredStatusIsClosedAndTheListIsConfigurable() {
        assertThat(OrderVerifier.evaluate(order("DELIVERED", item("prd_1", "TEE-M", 1)), "prd_1", null, 1, ELIGIBLE).check())
                .isEqualTo(OrderCheck.VERIFIED);
        Set<String> demo = OrderVerifier.normalize(java.util.List.of(" closed", "Confirmed ", ""));
        assertThat(demo).containsExactlyInAnyOrder("CLOSED", "CONFIRMED");
        assertThat(OrderVerifier.evaluate(order("CONFIRMED", item("prd_1", "TEE-M", 1)), "prd_1", null, 1, demo).check())
                .isEqualTo(OrderCheck.VERIFIED);
        assertThat(OrderVerifier.evaluate(order(null, item("prd_1", "TEE-M", 1)), "prd_1", null, 1, demo).check())
                .isEqualTo(OrderCheck.NOT_DELIVERED);
    }
}
