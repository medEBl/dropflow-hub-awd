package com.dropflow.echangesservice.client.dto;

/**
 * The part of M1's SKU lookup that M6 reads: GET /api/products/sku/{sku} on produits-service.
 * Unknown fields are ignored.
 */
public record SkuView(String productId, String sku, String productStatus, boolean variantActive, int availableStock) {
}
