package com.esprit.microservice.order.exception;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

// Corps JSON renvoye quand une erreur se produit
public record ErrorResponse(
        Instant timestamp,
        @Schema(example = "404") int status,
        @Schema(example = "Not Found") String error,
        @Schema(example = "Commande introuvable : 99999") String message) {
}
