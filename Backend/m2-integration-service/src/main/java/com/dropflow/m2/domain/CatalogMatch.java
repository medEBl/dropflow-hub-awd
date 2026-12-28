package com.dropflow.m2.domain;

/** Correspondance SKU → produit de M1, enregistrée avec la commande importée (M3 en a besoin pour /deduct). */
public record CatalogMatch(String productId, String supplierId) {
}
