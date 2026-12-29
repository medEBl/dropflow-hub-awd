package com.esprit.microservice.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.esprit.microservice.order.enums.CallOutcome;
import jakarta.validation.constraints.NotNull;

// Corps de POST /api/orders/{id}/calls
public record CallRequest(
        @Schema(description = "Facultatif : remplace par l'utilisateur du token", example = "agent1") String agentId,             // facultatif avec Keycloak : remplace par l'utilisateur du token
        @NotNull @Schema(example = "ANSWERED") CallOutcome outcome) {
}
