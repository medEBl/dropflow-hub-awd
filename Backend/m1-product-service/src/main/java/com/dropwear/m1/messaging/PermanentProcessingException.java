package com.dropwear.m1.messaging;

/**
 * Erreur métier PERMANENTE détectée pendant le traitement (ex. SKU inexistant, état impossible à corriger par un rejeu) :
 * inutile de réessayer, le message part directement en dead-letter queue.
 */
public class PermanentProcessingException extends RuntimeException {

    public PermanentProcessingException(String message) {
        super(message);
    }

    public PermanentProcessingException(String message, Throwable cause) {
        super(message, cause);
    }
}
