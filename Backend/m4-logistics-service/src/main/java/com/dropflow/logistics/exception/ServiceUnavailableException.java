package com.dropflow.logistics.exception;

/** Un microservice appelé ne répond pas -> HTTP 503. */
public class ServiceUnavailableException extends RuntimeException {

    public ServiceUnavailableException(String message) {
        super(message);
    }
}
