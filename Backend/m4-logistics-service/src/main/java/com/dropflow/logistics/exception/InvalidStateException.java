package com.dropflow.logistics.exception;

/** Action impossible dans l'état actuel du colis (ex. expédier un colis non emballé) => HTTP 409. */
public class InvalidStateException extends RuntimeException {

    public InvalidStateException(String message) {
        super(message);
    }
}
