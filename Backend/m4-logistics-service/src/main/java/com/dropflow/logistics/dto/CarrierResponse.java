package com.dropflow.logistics.dto;

import com.dropflow.logistics.enums.CarrierType;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Société de livraison")
public record CarrierResponse(
        @Schema(example = "3") Long id,
        @Schema(example = "Rapid-Poste") String name,
        @Schema(example = "MANUAL") CarrierType apiType
) {
}
