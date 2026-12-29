package com.esprit.microservice.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

// Corps de PUT /api/orders/{id}/confirm
public record ConfirmRequest(
        @Schema(description = "Facultatif : remplace par l'utilisateur du token", example = "agent1") String agentId,             // facultatif avec Keycloak : remplace par l'utilisateur du token
        @NotBlank @Schema(example = "12 rue de Marseille, Tunis") String verifiedAddress,
        @Schema(example = "Livrer apres 17 h") String notes) {
}
