package com.dropflow.m2.messaging;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.retry.RepublishMessageRecoverer;
import org.springframework.stereotype.Component;

import com.dropflow.m2.client.ProductServiceUnavailableException;
import com.dropflow.m2.service.OrderImportService;

/**
 * Appelé quand les 3 essais ont échoué :
 * 1. le message part dans m2.webhooks.received.dlq, avec la pile d'exception en en-têtes (x-exception-message…) ;
 * 2. le webhook passe en QUARANTINED et WEBHOOK_SYNC_FAILED est publié (alerte pour M7).
 * La commande n'est pas perdue : POST /api/integrations/shops/{id}/sync la rejoue.
 */
@Component
public class QuarantineRecoverer implements MessageRecoverer {

    private static final Logger log = LoggerFactory.getLogger(QuarantineRecoverer.class);

    private final RepublishMessageRecoverer deadLetter;
    private final OrderImportService orderImportService;

    public QuarantineRecoverer(RabbitTemplate rabbitTemplate, OrderImportService orderImportService,
                               MessagingProperties properties) {
        this.deadLetter = new RepublishMessageRecoverer(rabbitTemplate, properties.deadLetterExchange(),
                MessagingProperties.deadLetterQueueOf(properties.queues().webhookReceived()));
        this.orderImportService = orderImportService;
    }

    @Override
    public void recover(Message message, Throwable cause) {
        deadLetter.recover(message, cause);
        Object rawOrderId = message.getMessageProperties().getHeaders().get(EventPublisher.HEADER_RAW_ORDER_ID);
        String reason = readableReason(cause);
        log.warn("event=message_dead_lettered rawOrderId={} attempts=3 reason={}", rawOrderId, reason);
        if (rawOrderId != null) {
            orderImportService.quarantine(UUID.fromString(rawOrderId.toString()), reason);
        }
    }

    /** Message le plus parlant de la chaîne : celui de l'indisponibilité de M1 s'il y en a une, sinon la cause racine. */
    private static String readableReason(Throwable cause) {
        Throwable root = cause;
        for (Throwable t = cause; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof ProductServiceUnavailableException) {
                return t.getMessage();
            }
            root = t;
        }
        return root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName();
    }
}
