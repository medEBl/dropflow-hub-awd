package com.dropwear.m1.messaging;

/** Message malformé ou invalide (JSON illisible, champ obligatoire absent, mauvais type d'événement) : erreur PERMANENTE. */
public class InvalidMessageException extends RuntimeException {

    public InvalidMessageException(String message) {
        super(message);
    }

    public InvalidMessageException(String message, Throwable cause) {
        super(message, cause);
    }
}
