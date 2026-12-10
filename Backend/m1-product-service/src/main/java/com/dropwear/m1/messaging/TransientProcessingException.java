package com.dropwear.m1.messaging;

/** Erreur TEMPORAIRE (base indisponible, traitement concurrent en cours…) : le consommateur réessaie avec backoff. */
public class TransientProcessingException extends RuntimeException {

    public TransientProcessingException(String message) {
        super(message);
    }

    public TransientProcessingException(String message, Throwable cause) {
        super(message, cause);
    }
}
