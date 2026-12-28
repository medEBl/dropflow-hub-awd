package com.esprit.microservice.order.exception;

// Regle metier non respectee : sera transformee en reponse HTTP 409 Conflict
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
