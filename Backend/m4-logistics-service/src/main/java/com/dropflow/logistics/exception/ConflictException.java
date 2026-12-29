package com.dropflow.logistics.exception;

/** Opération refusée par l'état des données (nom déjà pris, transporteur utilisé) -> HTTP 409. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
