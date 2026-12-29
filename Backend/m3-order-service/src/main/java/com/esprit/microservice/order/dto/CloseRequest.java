package com.esprit.microservice.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;

// Corps de PUT /api/orders/{id}/close (commande livree, cloturee)
public record CloseRequest(
        @Schema(description = "Facultatif : remplace par l'utilisateur du token", example = "logistic1") String agentId) {
}
