package com.dropflow.support.exception;

/** 409: a ticket that was answered or closed is a conversation; it can no longer be edited or deleted. */
public class TicketAnsweredException extends RuntimeException {

    public TicketAnsweredException(String id) {
        super("Ticket " + id + " was already answered or closed: it cannot be edited or deleted");
    }
}
