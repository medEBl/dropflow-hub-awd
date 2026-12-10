package com.dropwear.m1.domain;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Variante d'un produit = un SKU (couleur, taille, édition…), avec son prix de gros et ses compteurs de stock.
 *
 * <p>Invariant maintenu par toutes les opérations de stock : {@code availableStock = physicalStock - reservedStock}.
 * {@code availableStock} est stocké (et non recalculé) pour permettre un filtre atomique « availableStock &gt;= q »
 * dans un findAndModify.
 */
@Getter
@Setter
@NoArgsConstructor
public class ProductVariant {

    private String sku;

    private Map<String, String> attributes = new LinkedHashMap<>();

    /** Prix de gros fournisseur (stocké en Decimal128). */
    private BigDecimal wholesalePrice;

    /** Stock physique présent chez le fournisseur / au dépôt. */
    private int physicalStock;

    /** Somme des quantités restantes des réservations ACTIVE de tous les marchands. */
    private int reservedStock;

    /** Stock partagé libre = physicalStock - reservedStock. */
    private int availableStock;

    /** Seuil d'alerte « stock faible » (sur le stock partagé disponible). */
    private int lowStockThreshold;

    /** Vrai tant qu'une alerte STOCK_LOW_ALERT a été émise pour le franchissement en cours (alerte sur transition). */
    private boolean lowStockAlerted;

    private boolean active = true;
}
