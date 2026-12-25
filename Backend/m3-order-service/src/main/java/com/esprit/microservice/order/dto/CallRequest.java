package com.esprit.microservice.order.dto;

import com.esprit.microservice.order.enums.CallOutcome;
import jakarta.validation.constraints.NotNull;

// Corps de POST /api/orders/{id}/calls
public record CallRequest(
        String agentId,             // facultatif avec Keycloak : remplace par l'utilisateur du token
        @NotNull CallOutcome outcome) {
}
