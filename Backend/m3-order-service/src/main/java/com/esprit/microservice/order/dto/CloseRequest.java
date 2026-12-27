package com.esprit.microservice.order.dto;

// Corps de PUT /api/orders/{id}/close (commande livree, cloturee)
public record CloseRequest(
        String agentId) {           // facultatif avec Keycloak : remplace par l'utilisateur du token
}
