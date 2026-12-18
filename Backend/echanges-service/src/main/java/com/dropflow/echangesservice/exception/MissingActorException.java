package com.dropflow.echangesservice.exception;

import lombok.Getter;

/** No token and no actor field in the body (security disabled): answered like a validation error. */
@Getter
public class MissingActorException extends RuntimeException {

    private final String field;

    public MissingActorException(String field) {
        super(field + " is required when no access token is sent");
        this.field = field;
    }
}
