package com.dropflow.echangesservice.client.dto;

import java.util.List;

/**
 * The part of M1's product that M6 reads: GET /api/products/{id} on produits-service.
 * M1 counts stock per variant (SKU); unknown fields are ignored.
 */
public record ProductView(String id, String status, List<Variant> variants) {

    public record Variant(String sku, int availableStock, boolean active) {
    }
}
