package com.esprit.microservice.order.exception;

import java.time.Instant;

// Corps JSON renvoye quand une erreur se produit
public record ErrorResponse(Instant timestamp, int status, String error, String message) {
}
