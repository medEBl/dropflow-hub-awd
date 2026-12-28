package com.dropflow.logistics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Corps de POST /parcels/{id}/pack (contrat de la slide 36). */
@Schema(description = "Validation de l'emballage par l'agent logistique")
public record PackRequest(

        @Schema(description = "Agent logistique qui vérifie et emballe", example = "agt_log_03")
        @NotBlank(message = "logisticsAgentId is required")
        @Size(max = 64)
        String logisticsAgentId,

        @Schema(description = "Société de livraison", example = "Aramex Tunisie")
        @NotBlank(message = "carrierName is required")
        @Size(max = 100)
        String carrierName,

        @Schema(description = "Poids du colis en grammes", example = "450")
        @NotNull(message = "packageWeightGrams is required")
        @Positive(message = "packageWeightGrams must be positive")
        Integer packageWeightGrams,

        @Schema(description = "Dimensions (optionnel)", example = "20x15x8 cm")
        @Size(max = 50)
        String dimensions,

        @Schema(description = "Remarque du contrôle qualité (optionnel)", example = "Produit conforme, scellé")
        @Size(max = 500)
        String qualityNotes
) {
}
