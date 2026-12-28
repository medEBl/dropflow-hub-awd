package com.dropflow.echangesservice.event;

/** An event M6 publishes to RabbitMQ once the database transaction that caused it has committed. */
public sealed interface ExchangeEvent permits ExchangeApprovedEvent, ExchangeLoggedEvent {

    String eventType();

    String eventId();

    Long exchangeId();

    String routingKey();
}
