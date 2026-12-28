package com.dropflow.echangesservice.client.dto;

import java.util.List;

/**
 * The part of M3's order that M6 reads: GET /api/orders/{orderId} on commandes-service.
 * Unknown fields are ignored.
 */
public record OrderView(String id, String status, List<Item> items) {

    /** @param variantSku the exact size or colour ordered; null on orders created before M3 stored it */
    public record Item(String productId, String variantSku, int quantity) {
    }
}
