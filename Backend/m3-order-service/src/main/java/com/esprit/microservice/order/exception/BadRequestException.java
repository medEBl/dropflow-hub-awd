package com.esprit.microservice.order.exception;

// Requete incomplete ou incorrecte -> 400
public class BadRequestException extends RuntimeException {
    public BadRequestException(String message) {
        super(message);
    }
}
