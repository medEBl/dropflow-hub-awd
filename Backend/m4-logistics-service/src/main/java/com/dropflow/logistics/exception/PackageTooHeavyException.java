package com.dropflow.logistics.exception;

/** Poids au-dessus de la limite de la configuration -> HTTP 400. */
public class PackageTooHeavyException extends RuntimeException {

    public PackageTooHeavyException(String message) {
        super(message);
    }
}
