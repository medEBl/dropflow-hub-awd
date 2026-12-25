package com.dropflow.support.exception;

/** 404: no ticket with this id, or it belongs to another merchant. */
public class TicketNotFoundException extends RuntimeException {

    public TicketNotFoundException(String id) {
        super("Ticket " + id + " not found");
    }
}
