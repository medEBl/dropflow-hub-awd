package com.dropflow.echangesservice.client.dto;

/**
 * Whether M1 can supply a replacement, worked out by integration.StockChecker from M1's product or SKU answer.
 *
 * @param requested the replacement asked for: an M1 product id ({@code prd_...}) or a SKU
 * @param productId M1 id of the product to ship; null when M1 does not know it
 * @param sku       the exact variant to ship; null when unknown, or when the product has several and none was chosen
 * @param stock     units available at M1; 0 when the product is unknown or not on sale
 */
public record ProductAvailability(String requested, String productId, String sku, boolean available, int stock) {
}
