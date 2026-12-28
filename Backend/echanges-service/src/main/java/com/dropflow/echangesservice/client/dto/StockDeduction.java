package com.dropflow.echangesservice.client.dto;

/**
 * Body of M1's PUT /api/products/{id}/deduct.
 *
 * @param orderId M1's idempotency key: the same one never deducts twice. M6 sends its own exchange reference,
 *                because the customer's order id was already used by M3 for the original sale
 */
public record StockDeduction(String orderId, String variantSku, int quantity) {
}
