package com.esprit.microservice.order.producer;

import com.esprit.microservice.order.config.RabbitMQConfig;
import com.esprit.microservice.order.entity.Order;
import com.esprit.microservice.order.entity.OrderItem;
import com.esprit.microservice.order.event.OrderCancelledEvent;
import com.esprit.microservice.order.event.OrderConfirmedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;


@Service
public class OrderEventProducer {

    private static final Logger log = LoggerFactory.getLogger(OrderEventProducer.class);

    private final RabbitTemplate rabbitTemplate;

    public OrderEventProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publishOrderConfirmed(Order order) {
        OrderItem first = order.getItems().isEmpty() ? null : order.getItems().get(0);
        OrderConfirmedEvent event = OrderConfirmedEvent.of(String.valueOf(order.getId()), order.getMerchantId(),
                first == null ? null : first.getProductId(), first == null ? null : first.getVariantSku(),
                order.getTotalAmount(),
                order.getItems().stream()
                        .map(i -> new OrderConfirmedEvent.Item(i.getProductId(), i.getVariantSku(), i.getQuantity()))
                        .toList());
        sendAfterCommit(RabbitMQConfig.ORDER_CONFIRMED_KEY, event.eventId(), event.event(), event);
    }

    public void publishOrderCancelled(Order order) {
        OrderItem first = order.getItems().isEmpty() ? null : order.getItems().get(0);
        OrderCancelledEvent event = OrderCancelledEvent.of(String.valueOf(order.getId()), order.getMerchantId(),
                first == null ? null : first.getProductId(), first == null ? null : first.getVariantSku(),
                order.getNotes());
        sendAfterCommit(RabbitMQConfig.ORDER_CANCELLED_KEY, event.eventId(), event.event(), event);
    }

    // On publie APRES le commit MySQL : on n'annonce jamais une confirmation qui serait annulee en base
    private void sendAfterCommit(String routingKey, String eventId, String eventName, Object event) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send(routingKey, eventId, eventName, event);
                }
            });
        } else {
            send(routingKey, eventId, eventName, event);
        }
    }

    private void send(String routingKey, String eventId, String eventName, Object event) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE, routingKey, event, message -> {
                // Memes proprietes que les messages de M1 et M2
                MessageProperties props = message.getMessageProperties();
                props.setMessageId(eventId);
                props.setType(eventName);
                props.setAppId("commandes-service");
                props.setHeader("x-source", OrderConfirmedEvent.SOURCE);
                props.getHeaders().remove("__TypeId__");   // nom de classe Java de M3 : inutile aux autres
                return message;
            });
            log.info("Evenement publie sur {} (cle {}) : {}", RabbitMQConfig.EXCHANGE, routingKey, event);
        } catch (AmqpException e) {
            // La commande est deja enregistree : on ne fait pas echouer la requete REST
            log.error("Echec de publication RabbitMQ (cle {}) : {}", routingKey, e.getMessage());
        }
    }
}
