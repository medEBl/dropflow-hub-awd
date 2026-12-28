package com.dropwear.m1.messaging.event;

import java.time.Instant;

/** Métadonnées communes d'un événement entrant ; chaque événement métier ajoute sa charge utile. */
public interface InboundEvent {

    String eventId();

    String event();

    String source();

    Instant timestamp();

    String correlationId();
}
