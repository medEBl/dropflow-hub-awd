package tn.esprit.autoloc.transactionservice.client;

import java.util.List;

/** Part of M3's order read by M5: GET /api/orders/{id} (Documentation/contracts/m3.md). */
public record OrderView(Long id, String merchantId, String status, List<Item> items) {

    public record Item(String productId, String variantSku, int quantity) {
    }
}
