package com.esprit.microservice.order.exception;

// Un microservice distant (M1) ne repond pas : sera transformee en reponse HTTP 503
public class ServiceUnavailableException extends RuntimeException {

    public ServiceUnavailableException(String message) {
        super(message);
    }
}
