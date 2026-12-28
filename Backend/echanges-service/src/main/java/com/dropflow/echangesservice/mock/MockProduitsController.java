package com.dropflow.echangesservice.mock;

import com.dropflow.echangesservice.client.dto.ProductView;
import com.dropflow.echangesservice.client.dto.SkuView;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;

/**
 * Stand-in for M1 produits-service ("mock" profile only), with the paths and answers of the real one.
 * <ul>
 *   <li>{@code prd_oos...} or SKU {@code OOS...} → out of stock (0)</li>
 *   <li>{@code prd_down...} or SKU {@code DOWN...} → 503 (M1 failing)</li>
 *   <li>{@code prd_missing...} or SKU {@code MISSING...} → 404 (unknown to M1)</li>
 *   <li>anything else → 50 in stock</li>
 * </ul>
 */
@Hidden
@Profile("mock")
@RestController
@RequestMapping("/mock/produits-service/api/products")
public class MockProduitsController {

    @GetMapping("/{productId}")
    public ResponseEntity<ProductView> product(@PathVariable String productId) {
        return answer(productId, stock -> new ProductView(productId, "ACTIVE",
                List.of(new ProductView.Variant("SKU-" + productId.toUpperCase(Locale.ROOT), stock, true))));
    }

    @GetMapping("/sku/{sku}")
    public ResponseEntity<SkuView> sku(@PathVariable String sku) {
        return answer(sku, stock -> new SkuView("prd_mock", sku, "ACTIVE", true, stock));
    }

    /** Accepted and forgotten: the stub keeps no stock. */
    @PutMapping({"/{productId}/deduct", "/{productId}/restock"})
    public void moveStock(@PathVariable String productId) {
    }

    private static <T> ResponseEntity<T> answer(String id, IntFunction<T> body) {
        String key = id.toLowerCase(Locale.ROOT).replaceFirst("^prd_", "");
        if (key.startsWith("down")) {
            return ResponseEntity.status(503).build();
        }
        if (key.startsWith("missing")) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(body.apply(key.startsWith("oos") ? 0 : 50));
    }
}
