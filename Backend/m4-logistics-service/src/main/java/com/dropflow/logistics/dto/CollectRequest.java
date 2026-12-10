package com.dropflow.logistics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/** Corps OPTIONNEL de PUT /pickups/{id}/collect. Sans corps : produit récupéré normalement. */
@Schema(description = "Résultat du passage de l'agent chez le fournisseur")
public record CollectRequest(

        @Schema(description = "Agent logistique ayant effectué la collecte", example = "agt_log_03")
        @Size(max = 64)
        String logisticsAgentId,

        @Schema(description = "false = produit indisponible ou refusé : le colis passe en ANOMALY", example = "true")
        Boolean productAvailable,

        @Schema(description = "Remarque libre", example = "Récupéré à 10h, carton d'origine intact")
        @Size(max = 500)
        String notes
) {
    public boolean isProductAvailable() {
        return productAvailable == null || productAvailable;
    }
}
