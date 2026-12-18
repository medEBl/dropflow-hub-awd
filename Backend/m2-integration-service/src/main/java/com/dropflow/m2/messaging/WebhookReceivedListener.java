package com.dropflow.m2.messaging;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import com.dropflow.m2.messaging.event.M2Events;
import com.dropflow.m2.service.OrderImportService;

/**
 * Consomme WEBHOOK_RECEIVED et lance l'import. Une exception (M1 indisponible) déclenche le retry RabbitMQ :
 * 3 essais avec backoff exponentiel (1 s, 2 s), puis QuarantineRecoverer (dead-letter + quarantaine).
 */
@Component
public class WebhookReceivedListener {

    private static final Logger log = LoggerFactory.getLogger(WebhookReceivedListener.class);

    private final OrderImportService orderImportService;

    public WebhookReceivedListener(OrderImportService orderImportService) {
        this.orderImportService = orderImportService;
    }

    @RabbitListener(queues = "${dropflow.messaging.queues.webhook-received:m2.webhooks.received}")
    public void onWebhookReceived(M2Events.WebhookReceived event) {
        log.info("event=message_received type={} eventId={} externalOrderId={} correlationId={}",
                event.event(), event.eventId(), event.externalOrderId(), event.correlationId());
        orderImportService.process(UUID.fromString(event.rawOrderId()));
    }
}
