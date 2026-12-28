package com.esprit.microservice.order.enums;

public enum OrderStatus {
    PENDING_CALL,   // commande importee, en attente d'un appel
    TO_CALL_BACK,   // client injoignable, a rappeler
    CONFIRMED,      // confirmee par l'agent
    CANCELLED,      // annulee
    CLOSED          // cloturee (livraison terminee)
}
