package com.dropflow.echangesservice.mock;

import com.dropflow.echangesservice.client.dto.OrderView;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Stand-in for M3 commandes-service until it exists ("mock" profile only).
 * The order id decides the answer, so every case can be tried from Swagger:
 * <ul>
 *   <li>{@code ord_missing...} → 404 (order does not exist)</li>
 *   <li>{@code ord_down...} → 503 (M3 failing: triggers the Resilience4j fallback)</li>
 *   <li>{@code ord_shipped...} → status SHIPPED (not delivered yet)</li>
 *   <li>anything else → DELIVERED, containing prd_tshirt_m x2, prd_tshirt_l x1, prd_shoes_42 x1</li>
 * </ul>
 */
@Hidden
@Profile("mock")
@RestController
@RequestMapping("/mock/commandes-service/api/orders")
public class MockCommandesController {

    static final List<OrderView.Item> ITEMS = List.of(
            new OrderView.Item("prd_tshirt_m", "TSHIRT-M", 2),
            new OrderView.Item("prd_tshirt_l", "TSHIRT-L", 1),
            new OrderView.Item("prd_shoes_42", "SHOES-42", 1));

    @GetMapping("/{orderId}")
    public ResponseEntity<OrderView> order(@PathVariable String orderId) {
        if (orderId.startsWith("ord_missing")) {
            return ResponseEntity.notFound().build();
        }
        if (orderId.startsWith("ord_badid")) {
            return ResponseEntity.badRequest().build(); // what the real M3 answers for a non-numeric id
        }
        if (orderId.startsWith("ord_down")) {
            return ResponseEntity.status(503).build();
        }
        // Same statuses as the real M3: CONFIRMED = not delivered yet, CLOSED = delivered
        String status = orderId.startsWith("ord_shipped") ? "CONFIRMED" : "CLOSED";
        return ResponseEntity.ok(new OrderView(orderId, status, ITEMS));
    }
}
