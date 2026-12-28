package com.dropflow.logistics.service;

import com.dropflow.logistics.config.RabbitMQConfig;
import com.dropflow.logistics.event.ExchangeApprovedEvent;
import com.dropflow.logistics.event.OrderConfirmedEvent;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Consommateurs asynchrones de M4 (ACK manuel, slide 35) :
 * - ACK  seulement APRÈS l'insertion PostgreSQL (le service est transactionnel et a déjà commité) ;
 * - doublon (même commande / même échange) => ACK sans rien recréer (idempotence) ;
 * - erreur  => NACK sans requeue : grâce aux arguments x-dead-letter-* de la file (convention de l'équipe),
 *   RabbitMQ déplace le message dans "<file>.dlq" (ex. m4.orders.confirmed.dlq). Jamais perdu,
 *   jamais rejoué en boucle ; RabbitMQ ajoute l'en-tête x-death (file d'origine, raison "rejected").
 */
@Component
public class LogisticsEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(LogisticsEventConsumer.class);

    private final LogisticsService logisticsService;

    public LogisticsEventConsumer(LogisticsService logisticsService) {
        this.logisticsService = logisticsService;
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
            log.error("Event rejected to dead-letter queue {}{}: {} ({}: {})", queue, RabbitMQConfig.DLQ_SUFFIX,
                    event, ex.getClass().getSimpleName(), ex.getMessage());
            channel.basicNack(deliveryTag, false, false);
        }
    }
}
