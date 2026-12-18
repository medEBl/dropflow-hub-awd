package com.dropwear.m1.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Produit du catalogue B2B d'un fournisseur. Document auto-portant : les variantes (SKU) et leurs compteurs de stock
 * sont imbriquées, ce qui permet de modifier le stock d'un SKU par une seule opération atomique MongoDB
 * (findAndModify avec filtre $elemMatch + opérateur positionnel).
 *
 * <p>{@code supplierId} est une référence logique vers l'identité du fournisseur (aucune jointure inter-services).
 */
@Document(collection = "products")
@CompoundIndexes({
        // Un SKU est unique sur toute la plateforme (index multikey unique sur le tableau de variantes).
        @CompoundIndex(name = "variants_sku_unique", def = "{'variants.sku': 1}", unique = true),
        @CompoundIndex(name = "status_createdAt", def = "{'status': 1, 'createdAt': -1}")
})
@Getter
@Setter
@NoArgsConstructor
public class Product {

    @Id
    private String id;

    @Indexed
    private String supplierId;

    private String name;

    private String description;

    private String brand;

    /** Lien http(s) vers la photo du produit (aucun fichier n'est stocké par M1). */
    private String imageUrl;

    private String category;

    private String currency;

    private ProductStatus status;

    /** Attributs libres au niveau produit (matière, garantie…) : schéma flexible. */
    private Map<String, String> attributes = new LinkedHashMap<>();

    private List<ProductVariant> variants = new ArrayList<>();

    private Instant createdAt;

    private Instant updatedAt;

    public Optional<ProductVariant> findVariant(String sku) {
        return variants.stream().filter(v -> v.getSku().equals(sku)).findFirst();
    }
}
