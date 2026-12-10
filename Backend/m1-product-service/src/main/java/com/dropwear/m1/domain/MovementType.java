package com.dropwear.m1.domain;

public enum MovementType {
    /** Stock initial à la publication. */
    INITIAL_STOCK,
    /** Verrouillage d'un quota pour un marchand : available -q, reserved +q. */
    RESERVATION,
    /** Annulation d'une réservation : available +q, reserved -q. */
    RELEASE,
    /** Expiration d'une réservation : available +q, reserved -q. */
    EXPIRATION,
    /** Sortie définitive pour une commande confirmée : physical -q (reserved -q ou available -q). */
    DEDUCTION,
    /** Annulation d'une sortie (commande annulée) : physical +q, available +q. */
    DEDUCTION_REVERSAL,
    /** Réapprovisionnement : physical +q, available +q. */
    RESTOCK,
    /** Correction du stock physique par le fournisseur (valeur absolue). */
    ADJUSTMENT
}
