package com.dropflow.logistics.dto;

import com.dropflow.logistics.enums.PickupStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

@Schema(description = "Mission de collecte chez le fournisseur")
public record PickupResponse(
        @Schema(example = "7") Long id,
        @Schema(description = "Colis associé (à utiliser dans /parcels/{id})", example = "88") Long parcelId,
        @Schema(example = "1042") Long orderId,
        @Schema(example = "sup_12") String supplierId,
        @Schema(example = "prd_901") String productId,
        @Schema(description = "Tout ce qu'il faut collecter") List<ItemResponse> items,
        @Schema(example = "TO_COLLECT") PickupStatus status,
        Instant scheduledAt,
        Instant collectedAt,
        @Schema(example = "agt_log_03") String collectedBy,
        String notes
) {
}
