package com.dropflow.logistics.dto;

import com.dropflow.logistics.enums.CarrierType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Corps de POST /carriers et PUT /carriers/{id}. */
@Schema(description = "Société de livraison à créer ou à modifier")
public record CarrierRequest(

        @Schema(description = "Nom, unique (majuscules ignorées)", example = "Rapid-Poste")
        @NotBlank(message = "name is required")
        @Size(max = 100)
        String name,

        @Schema(description = "MANUAL par défaut", example = "MANUAL")
        CarrierType apiType
) {
}
