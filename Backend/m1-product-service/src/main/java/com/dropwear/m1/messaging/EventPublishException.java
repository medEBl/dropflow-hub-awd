package com.dropwear.m1.messaging;

/** La publication RabbitMQ n'a pas été confirmée par le broker (nack, timeout, message non routable). */
public class EventPublishException extends RuntimeException {

    public EventPublishException(String message) {
        super(message);
    }

    public EventPublishException(String message, Throwable cause) {
        super(message, cause);
    }
}
