package com.dropflow.echangesservice.client.dto;

/**
 * Body of M1's PUT /api/products/{id}/restock.
 *
 * @param referenceId M1's idempotency key: the same one never restocks twice
 */
public record StockRestock(String variantSku, int quantity, String referenceId) {
}
