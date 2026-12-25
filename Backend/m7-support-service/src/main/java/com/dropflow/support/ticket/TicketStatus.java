package com.dropflow.support.ticket;

/** OPEN (waiting for an answer) → ANSWERED (at least one reply) → CLOSED. An OPEN ticket can also be closed directly. */
public enum TicketStatus {
    OPEN, ANSWERED, CLOSED
}
