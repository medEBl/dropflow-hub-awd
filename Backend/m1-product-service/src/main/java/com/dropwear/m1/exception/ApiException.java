package com.dropwear.m1.exception;

import org.springframework.http.HttpStatus;

/** Erreur métier mappée sur un statut HTTP (réponse RFC 7807 construite par {@code ApiExceptionHandler}). */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    /** Code applicatif stable (ex. INSUFFICIENT_STOCK) pour les clients. */
    public String getCode() {
        return code;
    }
}
