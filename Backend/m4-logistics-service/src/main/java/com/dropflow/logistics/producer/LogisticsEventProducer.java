package com.dropflow.logistics.producer;

import com.dropflow.logistics.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Publie les événements de M4 sur l'exchange "dropflow.events.topic".
 * L'envoi est fait APRÈS le commit de la transaction PostgreSQL : on n'annonce jamais à M5
 * une livraison qui aurait finalement été annulée (rollback) en base.
 */
@Component
public class LogisticsEventProducer {

    private static final Logger log = LoggerFactory.getLogger(LogisticsEventProducer.class);

    private final RabbitTemplate rabbitTemplate;

    public LogisticsEventProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publish(String routingKey, Object event) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send(routingKey, event);
                }
            });
        } else {
            send(routingKey, event);
        }
    }

    private void send(String routingKey, Object event) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.EVENTS_EXCHANGE, routingKey, event);
            log.info("Event published [{}] {}", routingKey, event);
        } catch (AmqpException ex) {
            // Le travail en entrepôt n'est pas bloqué si RabbitMQ est indisponible (slide 35).
            // Évolution prévue : pattern Outbox pour republier automatiquement.
            log.error("RabbitMQ unavailable, event NOT published [{}] {}", routingKey, event, ex);
        }
    }
}
