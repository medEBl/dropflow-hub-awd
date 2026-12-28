package com.dropflow.logistics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Corps de PUT /parcels/{id}/fail : livraison échouée (cas alternatif de la slide 6). */
@Schema(description = "Échec de livraison signalé par le transporteur")
public record FailRequest(

        @Schema(description = "Motif de l'échec", example = "Client absent après 2 passages")
        @NotBlank(message = "reason is required")
        @Size(max = 500)
        String reason
) {
}
