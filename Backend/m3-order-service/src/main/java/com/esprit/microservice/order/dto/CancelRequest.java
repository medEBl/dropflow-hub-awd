package com.esprit.microservice.order.dto;

// Corps de PUT /api/orders/{id}/cancel
public record CancelRequest(
        String agentId,             // facultatif avec Keycloak : remplace par l'utilisateur du token
        String reason) {
}
