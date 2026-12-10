package com.dropwear.m1.exception;

import org.springframework.http.HttpStatus;

/** 403 : l'identité authentifiée n'est pas propriétaire de la ressource ou ne correspond pas à l'identifiant fourni. */
public class ForbiddenOperationException extends ApiException {

    public ForbiddenOperationException(String message) {
        super(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }
}
