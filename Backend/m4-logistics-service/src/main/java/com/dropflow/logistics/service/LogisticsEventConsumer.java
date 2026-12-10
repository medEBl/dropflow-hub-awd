package com.dropflow.logistics.service;

import com.dropflow.logistics.config.RabbitMQConfig;
import com.dropflow.logistics.event.ExchangeApprovedEvent;
import com.dropflow.logistics.event.OrderConfirmedEvent;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Consommateurs asynchrones de M4 (ACK manuel, slide 35) :
 * - ACK  seulement APRÈS l'insertion PostgreSQL (le service est transactionnel et a déjà commité) ;
 * - doublon (même commande / même échange) => ACK sans rien recréer (idempotence) ;
 * - erreur  => le message est REPUBLIÉ dans la dead-letter queue de M4 (avec la raison de l'échec),
 *   puis acquitté. Même méthode que M1 : la DLQ fonctionne quelle que soit la façon dont la file a été
 *   déclarée (M3 déclare aussi dropflow.orders.confirmed, en file durable simple).
 *   Si la DLQ elle-même est injoignable : NACK sans requeue (pas de boucle infinie).
 */
@Component
public class LogisticsEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(LogisticsEventConsumer.class);

    private final LogisticsService logisticsService;
    private final RabbitTemplate rabbitTemplate;

    public LogisticsEventConsumer(LogisticsService logisticsService, RabbitTemplate rabbitTemplate) {
        this.logisticsService = logisticsService;
        this.rabbitTemplate = rabbitTemplate;
    }

    @RabbitListener(queues = RabbitMQConfig.ORDER_CONFIRMED_QUEUE)
    public void onOrderConfirmed(OrderConfirmedEvent event, Channel channel,
                                 @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {
        handle(channel, deliveryTag, RabbitMQConfig.ORDER_CONFIRMED_QUEUE, event,
                () -> logisticsService.createShipmentForOrder(event));
    }

    @RabbitListener(queues = RabbitMQConfig.EXCHANGE_APPROVED_QUEUE)
    public void onExchangeApproved(ExchangeApprovedEvent event, Channel channel,
                                   @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {
        handle(channel, deliveryTag, RabbitMQConfig.EXCHANGE_APPROVED_QUEUE, event,
                () -> logisticsService.createShipmentForExchange(event));
    }

    private void handle(Channel channel, long deliveryTag, String queue, Object event, Runnable action) throws IOException {
        try {
            action.run();
            channel.basicAck(deliveryTag, false);
        } catch (DataIntegrityViolationException duplicate) {
            // Deux livraisons simultanées du même message : la contrainte UNIQUE a refusé la seconde.
            log.warn("Duplicate event ignored: {}", event);
            channel.basicAck(deliveryTag, false);
        } catch (Exception ex) {
            log.error("Event rejected to dead-letter queue {}: {} ({})", RabbitMQConfig.DEAD_LETTER_QUEUE, event, ex.getMessage());
            if (sendToDeadLetterQueue(queue, event, ex)) {
                channel.basicAck(deliveryTag, false);
            } else {
                channel.basicNack(deliveryTag, false, false);
            }
        }
    }

    private boolean sendToDeadLetterQueue(String queue, Object event, Exception cause) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.DEAD_LETTER_EXCHANGE, RabbitMQConfig.DEAD_LETTER_QUEUE, event,
                    message -> {
                        message.getMessageProperties().setHeader("x-original-queue", queue);
                        message.getMessageProperties().setHeader("x-failure-reason", String.valueOf(cause.getMessage()));
                        message.getMessageProperties().setHeader("x-failure-type", cause.getClass().getSimpleName());
                        return message;
                    });
            return true;
        } catch (AmqpException e) {
            log.error("Dead-letter queue unreachable, message rejected: {}", e.getMessage());
            return false;
        }
    }
}
