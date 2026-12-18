package com.dropwear.m1.domain;

/**
 * ACTIVE    : quota verrouillé pour le marchand (consommable jusqu'à expiresAt).
 * CONSUMED  : entièrement consommé par des commandes confirmées (deduct).
 * CANCELLED : libéré volontairement (annulation marchand / commande annulée) ; le reste retourne au stock partagé.
 * EXPIRED   : libéré par la tâche planifiée après expiresAt.
 */
public enum ReservationStatus {
    ACTIVE, CONSUMED, CANCELLED, EXPIRED;

    public boolean isTerminal() {
        return this != ACTIVE;
    }
}
