package com.esprit.microservice.order.exception;

// Sera transformee en reponse HTTP 404 Not Found
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
