package tn.esprit.autoloc.transactionservice.client;

import java.math.BigDecimal;
import java.util.List;

/** Part of M1's product read by M5: GET /api/products/{id}. */
public record ProductView(String id, String supplierId, List<Variant> variants) {

    public record Variant(String sku, BigDecimal wholesalePrice) {
    }
}
