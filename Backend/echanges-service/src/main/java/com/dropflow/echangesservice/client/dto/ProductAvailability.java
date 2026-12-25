package com.dropflow.echangesservice.client.dto;

/**
 * Whether M1 can supply a replacement, worked out by integration.StockChecker from M1's product or SKU answer.
 *
 * @param productId the replacement asked for: an M1 product id ({@code prd_...}) or a SKU
 * @param stock     units available at M1; 0 when the product is unknown or not on sale
 */
public record ProductAvailability(String productId, boolean available, int stock) {
}
