package com.esprit.microservice.order.dto;

import jakarta.validation.constraints.NotBlank;

// Corps de PUT /api/orders/{id}/confirm
public record ConfirmRequest(
        String agentId,             // facultatif avec Keycloak : remplace par l'utilisateur du token
        @NotBlank String verifiedAddress,
        String notes) {
}
