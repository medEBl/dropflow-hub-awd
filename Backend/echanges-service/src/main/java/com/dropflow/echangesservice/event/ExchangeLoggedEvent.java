package com.dropflow.echangesservice.event;

import com.dropflow.echangesservice.entity.ExchangeRequest;
import com.dropflow.echangesservice.entity.enums.ExchangeStatus;

import java.time.Instant;
import java.util.UUID;

/** Routing key {@code exchange.logged}: every status change, for M7's customer/ticket history. */
public record ExchangeLoggedEvent(
        String eventType,
        String eventId,
        Instant occurredAt,
        Long exchangeId,
        String orderId,
        String merchantId,
        ExchangeStatus status,
        String actor,
        String reason) implements ExchangeEvent {

    /** The request's current status, who caused it, and an optional free-text reason. */
    public static ExchangeLoggedEvent of(ExchangeRequest exchange, String actor, String reason, Instant now) {
        return new ExchangeLoggedEvent(
                ExchangeEvents.LOGGED_TYPE,
                UUID.randomUUID().toString(),
                now,
                exchange.getId(),
                exchange.getOrderId(),
                exchange.getMerchantId(),
                exchange.getStatus(),
                actor == null ? null : actor.trim(),
                reason);
    }

    @Override
    public String routingKey() {
        return ExchangeEvents.LOGGED_ROUTING_KEY;
    }
}
