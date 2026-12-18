package com.esprit.microservice.order.dto;

import jakarta.validation.constraints.NotBlank;

// Corps de PUT /api/orders/{id}/close (commande livree, cloturee)
public record CloseRequest(
        @NotBlank String agentId) {
}
