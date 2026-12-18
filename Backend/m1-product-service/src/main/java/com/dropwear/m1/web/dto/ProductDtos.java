package com.dropwear.m1.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.dropwear.m1.domain.ProductStatus;

/** Contrats REST du catalogue (records immuables, validation Bean Validation aux frontières de l'API). */
public final class ProductDtos {

    /** SKU : 2 à 64 caractères alphanumériques, « . _ - » autorisés ; normalisé en MAJUSCULES côté serveur. */
    public static final String SKU_PATTERN = "^[A-Za-z0-9][A-Za-z0-9._-]{1,63}$";

    private ProductDtos() {
    }

    public record VariantRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "SKU unique (2-64 caractères) ; stocké en MAJUSCULES.", example = "HOOD-BOXY-BLK-M")
            @NotBlank @Pattern(regexp = SKU_PATTERN, message = "SKU invalide (2-64 caractères : lettres, chiffres, '.', '_', '-')") String sku,
            @Schema(description = "Attributs libres de la variante.", example = "{\"size\": \"M\", \"color\": \"Black\"}")
            @Size(max = 30) Map<String, String> attributes,
            @Schema(description = "Prix de gros dans la devise du produit (> 0).", example = "34.500")
            @NotNull @DecimalMin(value = "0.0", inclusive = false, message = "le prix de gros doit être > 0")
            @Digits(integer = 10, fraction = 3, message = "prix : 10 chiffres entiers et 3 décimales maximum") BigDecimal wholesalePrice,
            @Schema(description = "Stock physique initial ; 0 par défaut. Pour ajouter du stock ensuite : `PUT /restock`.", example = "100")
            @Min(0) @Max(10_000_000) Integer initialStock,
            @Schema(description = "Seuil d'alerte de stock bas ; défaut de la configuration (10).", example = "10")
            @Min(0) @Max(10_000_000) Integer lowStockThreshold) {
    }

    public record CreateProductRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "Hoodie Boxy")
            @NotBlank @Size(max = 200) String name,
            @Schema(example = "Hoodie coton épais, coupe oversize.")
            @Size(max = 4000) String description,
            @Schema(example = "Dropwear")
            @Size(max = 100) String brand,
            @Schema(description = "Lien http(s) vers la photo du produit (facultatif, 2000 caractères au plus). Vide à la mise à jour : retire l'image.",
                    example = "https://cdn.example.com/hoodie-boxy.jpg")
            @Size(max = 2000) @Pattern(regexp = "^(https?://\\S+)?$", message = "lien http(s) sans espace") String imageUrl,
            @Schema(example = "HOODIE")
            @Size(max = 100) String category,
            /** Optionnel pour un SUPPLIER (dérivé du jeton), obligatoire pour un ADMIN. */
            @Schema(description = "Obligatoire pour un ADMIN. Pour un SUPPLIER : à omettre (pris du jeton) ; une autre valeur est refusée (403).")
            @Size(max = 100) String supplierId,
            @Schema(description = "Devise ISO 4217 ; `TND` par défaut.", example = "TND")
            @Pattern(regexp = "^[A-Za-z]{3}$", message = "devise ISO 4217 sur 3 lettres") String currency,
            @Size(max = 30) Map<String, String> attributes,
            /** true (défaut) : produit ACTIVE publié au catalogue ; false : DRAFT. */
            Boolean publish,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Au moins une variante (SKU) ; 100 maximum.")
            @NotEmpty @Size(max = 100) @Valid List<VariantRequest> variants) {
    }

    public record UpdateProductRequest(
            @Size(min = 1, max = 200) String name,
            @Size(max = 4000) String description,
            @Size(max = 100) String brand,
            @Schema(description = "Lien http(s) vers la photo du produit (facultatif, 2000 caractères au plus). Vide à la mise à jour : retire l'image.",
                    example = "https://cdn.example.com/hoodie-boxy.jpg")
            @Size(max = 2000) @Pattern(regexp = "^(https?://\\S+)?$", message = "lien http(s) sans espace") String imageUrl,
            @Size(max = 100) String category,
            @Size(max = 30) Map<String, String> attributes) {
    }

    public record UpdateVariantRequest(
            @DecimalMin(value = "0.0", inclusive = false) @Digits(integer = 10, fraction = 3) BigDecimal wholesalePrice,
            @Size(max = 30) Map<String, String> attributes,
            @Min(0) @Max(10_000_000) Integer lowStockThreshold,
            Boolean active) {
    }

    public record ProductStatusRequest(@NotNull ProductStatus status) {
    }

    /** physicalStock / reservedStock ne sont exposés qu'au fournisseur propriétaire, à l'ADMIN et aux services. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record VariantResponse(
            String sku,
            Map<String, String> attributes,
            BigDecimal wholesalePrice,
            Integer physicalStock,
            Integer reservedStock,
            int availableStock,
            int lowStockThreshold,
            boolean active) {
    }

    public record ProductResponse(
            String id,
            String supplierId,
            String name,
            String description,
            String brand,
            String imageUrl,
            String category,
            String currency,
            ProductStatus status,
            Map<String, String> attributes,
            List<VariantResponse> variants,
            Instant createdAt,
            Instant updatedAt) {
    }

    /** Réponse de {@code GET /api/products/sku/{sku}} (vérification de SKU par M2). */
    public record SkuLookupResponse(
            String productId,
            String sku,
            String productName,
            String supplierId,
            ProductStatus productStatus,
            boolean variantActive,
            BigDecimal wholesalePrice,
            String currency,
            int availableStock) {
    }

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }
}
