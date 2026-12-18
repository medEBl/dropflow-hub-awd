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

    private static Optional<OrderView> order(String status, OrderView.Line... lines) {
        return Optional.of(new OrderView("ord_1", status, List.of(lines)));
    }

    @Test
    void deliveredOrderContainingTheProductIsVerified() {
        assertThat(OrderVerifier.evaluate(order("CLOSED", new OrderView.Line("prd_1", 2)), "prd_1", 2, ELIGIBLE))
                .isEqualTo(OrderCheck.VERIFIED);
    }

    @Test
    void statusIsCaseInsensitiveAndLinesOfTheSameProductAddUp() {
        Optional<OrderView> o = order("closed", new OrderView.Line("prd_1", 1), new OrderView.Line("prd_1", 1));
        assertThat(OrderVerifier.evaluate(o, "prd_1", 2, ELIGIBLE)).isEqualTo(OrderCheck.VERIFIED);
    }

    @Test
    void missingOrder() {
        assertThat(OrderVerifier.evaluate(Optional.empty(), "prd_1", 1, ELIGIBLE)).isEqualTo(OrderCheck.ORDER_NOT_FOUND);
    }

    @Test
    void notDeliveredYet() {
        assertThat(OrderVerifier.evaluate(order("CONFIRMED", new OrderView.Line("prd_1", 1)), "prd_1", 1, ELIGIBLE))
                .isEqualTo(OrderCheck.NOT_DELIVERED);
    }

    @Test
    void productNotInOrder() {
        assertThat(OrderVerifier.evaluate(order("CLOSED", new OrderView.Line("prd_2", 1)), "prd_1", 1, ELIGIBLE))
                .isEqualTo(OrderCheck.PRODUCT_NOT_IN_ORDER);
        assertThat(OrderVerifier.evaluate(Optional.of(new OrderView("ord_1", "DELIVERED", null)), "prd_1", 1, ELIGIBLE))
                .isEqualTo(OrderCheck.PRODUCT_NOT_IN_ORDER);
    }

    @Test
    void moreThanOrdered() {
        assertThat(OrderVerifier.evaluate(order("CLOSED", new OrderView.Line("prd_1", 1)), "prd_1", 2, ELIGIBLE))
                .isEqualTo(OrderCheck.QUANTITY_EXCEEDED);
    }

    @Test
    void m3DeliveredStatusIsClosedAndTheListIsConfigurable() {
        assertThat(OrderVerifier.evaluate(order("DELIVERED", new OrderView.Line("prd_1", 1)), "prd_1", 1, ELIGIBLE))
                .isEqualTo(OrderCheck.VERIFIED);
        Set<String> demo = OrderVerifier.normalize(java.util.List.of(" closed", "Confirmed ", ""));
        assertThat(demo).containsExactlyInAnyOrder("CLOSED", "CONFIRMED");
        assertThat(OrderVerifier.evaluate(order("CONFIRMED", new OrderView.Line("prd_1", 1)), "prd_1", 1, demo))
                .isEqualTo(OrderCheck.VERIFIED);
        assertThat(OrderVerifier.evaluate(order(null, new OrderView.Line("prd_1", 1)), "prd_1", 1, demo))
                .isEqualTo(OrderCheck.NOT_DELIVERED);
    }
}
