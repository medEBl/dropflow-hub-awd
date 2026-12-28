package com.dropflow.logistics.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Produit à mettre dans le colis")
public record ItemResponse(
        @Schema(example = "prd_901") String productId,
        @Schema(example = "TSHIRT-L") String sku,
        @Schema(description = "null si M3 ne l'a pas transmise", example = "2") Integer quantity
) {
}
