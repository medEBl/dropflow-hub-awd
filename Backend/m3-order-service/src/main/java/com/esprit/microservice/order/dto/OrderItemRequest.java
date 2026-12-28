package com.esprit.microservice.order.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record OrderItemRequest(
        @NotBlank String productId,
        @NotBlank String variantSku,   // SKU de la variante chez M1, obligatoire pour deduire le stock
        @Min(1) int quantity,
        @NotNull @DecimalMin("0.0") BigDecimal supplierPrice,
        @NotNull @DecimalMin("0.0") BigDecimal sellingPrice) {
}
