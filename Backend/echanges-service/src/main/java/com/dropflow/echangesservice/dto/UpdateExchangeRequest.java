package com.dropflow.echangesservice.dto;

import com.dropflow.echangesservice.entity.enums.ExchangeReason;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Body of PUT /api/exchanges/{id}. The order, the returned item and the merchant never change. */
public record UpdateExchangeRequest(

        @Schema(example = "DEFECTIVE")
        @NotNull
        ExchangeReason reason,

        @Schema(example = "The zip is broken")
        @Size(max = 500)
        String description,

        @Schema(example = "1")
        @NotNull @Min(1) @Max(100)
        Integer quantity,

        @Schema(description = "Replacement to ship: an M1 SKU or product id; defaults to the returned item", example = "HOOD-BOXY-BLK-L")
        @Size(max = 64)
        String replacementProductId
) {
}
