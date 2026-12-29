package com.esprit.microservice.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record OrderItemRequest(
        @NotBlank @Schema(example = "prd_584460c6ec1d") String productId,
        @NotBlank @Schema(example = "M3TEST-HOOD-BLK-M-3938") String variantSku,   // SKU de la variante chez M1, obligatoire pour deduire le stock
        @Min(1) @Schema(example = "2") int quantity,
        @NotNull @DecimalMin("0.0") @Schema(example = "34.5") BigDecimal supplierPrice,
        @NotNull @DecimalMin("0.0") @Schema(example = "59") BigDecimal sellingPrice) {
}
