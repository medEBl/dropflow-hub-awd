package com.dropflow.echangesservice.dto;

import com.dropflow.echangesservice.entity.enums.ExchangeReason;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Body of POST /api/exchanges. */
public record CreateExchangeRequest(

        @Schema(example = "ord_10452")
        @NotBlank @Size(max = 64)
        String orderId,

        @Schema(example = "prd_665f1c2a9b")
        @NotBlank @Size(max = 64)
        String productId,

        @Schema(description = "Exact size or colour sent back (M1 SKU). Leave it out: M6 reads it from the order; needed only when the order has several sizes of the product", example = "HOOD-BOXY-BLK-M")
        @Size(max = 64)
        String returnedSku,

        @Schema(description = "Merchant owning the order. For a caller with only the MERCHANT role, replaced by the token's merchant_id", example = "mrc_007")
        @NotBlank @Size(max = 64)
        String merchantId,

        @Schema(description = "Who opens the request. With a Keycloak token this is ignored and taken from the token (preferred_username); required only when security is disabled", example = "agt_call_07")
        @Size(max = 64)
        String requestedBy,

        @Schema(example = "WRONG_SIZE")
        @NotNull
        ExchangeReason reason,

        @Schema(example = "Customer ordered M, received S")
        @Size(max = 500)
        String description,

        @Schema(example = "1")
        @NotNull @Min(1) @Max(100)
        Integer quantity,

        @Schema(description = "Replacement to ship: an M1 SKU (precise size or colour) or an M1 product id; defaults to the returned item", example = "HOOD-BOXY-BLK-L")
        @Size(max = 64)
        String replacementProductId
) {

    public CreateExchangeRequest withActor(String requestedBy, String merchantId) {
        return new CreateExchangeRequest(orderId, productId, returnedSku, merchantId, requestedBy, reason, description, quantity,
                replacementProductId);
    }
}
