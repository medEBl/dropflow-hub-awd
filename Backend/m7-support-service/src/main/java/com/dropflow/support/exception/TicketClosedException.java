package com.dropflow.support.exception;

/** 409: a closed ticket cannot be answered or closed again. */
public class TicketClosedException extends RuntimeException {

    public TicketClosedException(String id) {
        super("Ticket " + id + " is closed");
    }
}
