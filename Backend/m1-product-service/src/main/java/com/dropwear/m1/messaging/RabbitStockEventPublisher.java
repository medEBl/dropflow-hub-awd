package com.dropwear.m1.messaging;

import java.util.Date;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import com.dropwear.m1.messaging.event.StockLowAlertEvent;

/**
 * Publication RabbitMQ fiable : message JSON PERSISTANT, mandatory (retour si non routable) et publisher confirm
 * attendu. Si le broker ne confirme pas, une {@link EventPublishException} est levée (jamais de perte silencieuse).
 */
@Component
public class RabbitStockEventPublisher implements StockEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(RabbitStockEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;
    private final MessagingProperties properties;

    public RabbitStockEventPublisher(RabbitTemplate rabbitTemplate, ObjectMapper objectMapper, MessagingProperties properties) {
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    @Override
    public void publishStockLowAlert(StockLowAlertEvent event) {
        publish(properties.getRoutingKeys().getStockLowAlert(), event.eventId(), event.event(), event.correlationId(),
                event.timestamp() != null ? Date.from(event.timestamp()) : new Date(), event);
    }

    private void publish(String routingKey, String eventId, String eventName, String correlationId, Date timestamp, Object payload) {
        byte[] body;
        try {
            body = objectMapper.writeValueAsBytes(payload);
        } catch (JsonProcessingException e) {
            throw new EventPublishException("Sérialisation JSON impossible pour " + eventName, e);
        }

        MessageProperties props = new MessageProperties();
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        props.setContentEncoding("UTF-8");
        props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        props.setMessageId(eventId);
        props.setType(eventName);
        props.setTimestamp(timestamp);
        props.setAppId("m1-product-service");
        if (correlationId != null) {
            props.setCorrelationId(correlationId);
        }
        props.setHeader("x-source", StockLowAlertEvent.SOURCE);

        CorrelationData confirmation = new CorrelationData(eventId);
        try {
            rabbitTemplate.send(properties.getExchange(), routingKey, new Message(body, props), confirmation);
            CorrelationData.Confirm confirm = confirmation.getFuture()
                    .get(properties.getPublishConfirmTimeout().toMillis(), TimeUnit.MILLISECONDS);
            if (!confirm.isAck()) {
                throw new EventPublishException("Publication refusée par le broker (nack) : " + confirm.getReason());
            }
            if (confirmation.getReturned() != null) {
                throw new EventPublishException("Message non routable (aucune file liée) : exchange="
                        + properties.getExchange() + " routingKey=" + routingKey);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EventPublishException("Publication interrompue", e);
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            if (e instanceof EventPublishException publishException) {
                throw publishException;
            }
            throw new EventPublishException("Publication non confirmée pour " + eventName + " (" + e.getClass().getSimpleName() + ")", e);
        }
        log.info("event=message_published type={} eventId={} exchange={} routingKey={}", eventName, eventId,
                properties.getExchange(), routingKey);
    }
}
