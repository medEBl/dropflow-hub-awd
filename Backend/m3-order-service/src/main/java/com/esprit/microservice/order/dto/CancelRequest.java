package com.esprit.microservice.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;

// Corps de PUT /api/orders/{id}/cancel
public record CancelRequest(
        @Schema(description = "Facultatif : remplace par l'utilisateur du token", example = "agent1") String agentId,             // facultatif avec Keycloak : remplace par l'utilisateur du token
        @Schema(example = "Le client a change d'avis") String reason) {
}
