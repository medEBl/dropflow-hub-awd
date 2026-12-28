package com.dropflow.echangesservice.event;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends {@link ExchangeEvent}s to RabbitMQ <b>after</b> the database commit: a rolled-back change
 * (409, 503, validation error...) never produces an event.
 * <p>
 * If RabbitMQ is down the HTTP request still succeeds (the change is already saved): the event is logged at
 * ERROR level with its full content so it can be replayed by hand. A transactional outbox would remove this gap;
 * it is out of scope for this mini-project and noted in the contract.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExchangeEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(ExchangeEvent event) {
        try {
            rabbitTemplate.convertAndSend(ExchangeEvents.EXCHANGE, event.routingKey(), event, message -> {
                message.getMessageProperties().setMessageId(event.eventId());
                return message;
            });
            log.info("Published {} {} for exchange {}", event.eventType(), event.eventId(), event.exchangeId());
        } catch (AmqpException e) {
            log.error("RabbitMQ unavailable, event NOT published: {} -> {}", e.getMessage(), event);
        }
    }
}
