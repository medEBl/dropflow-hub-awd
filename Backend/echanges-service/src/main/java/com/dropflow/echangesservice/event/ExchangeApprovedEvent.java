package com.dropflow.echangesservice.event;

import com.dropflow.echangesservice.entity.ExchangeRequest;
import com.dropflow.echangesservice.entity.enums.ItemCondition;

import java.time.Instant;
import java.util.UUID;

/**
 * Routing key {@code exchange.approved}: M4 ships {@code replacementSku} to the customer.
 * M1's stock is already up to date when this is sent (integration.StockMover): M1 must not move it again.
 * {@code restock} says whether the returned unit was put back in stock.
 */
public record ExchangeApprovedEvent(
        String eventType,
        String eventId,
        Instant occurredAt,
        Long exchangeId,
        String orderId,
        String merchantId,
        String productId,
        String returnedSku,
        String replacementProductId,
        String replacementSku,
        int quantity,
        boolean restock,
        ItemCondition itemCondition) implements ExchangeEvent {

    /** Call only for an approved request: it always has an inspection. */
    public static ExchangeApprovedEvent of(ExchangeRequest exchange, Instant now) {
        return new ExchangeApprovedEvent(
                ExchangeEvents.APPROVED_TYPE,
                UUID.randomUUID().toString(),
                now,
                exchange.getId(),
                exchange.getOrderId(),
                exchange.getMerchantId(),
                exchange.getProductId(),
                exchange.getReturnedSku(),
                exchange.getReplacementProductId(),
                exchange.getReplacementSku(),
                exchange.getQuantity(),
                exchange.getInspection().isRestockable(),
                exchange.getInspection().getItemCondition());
    }

    @Override
    public String routingKey() {
        return ExchangeEvents.APPROVED_ROUTING_KEY;
    }
}
