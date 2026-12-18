package com.dropflow.m2.messaging;

import java.time.Instant;
import java.util.Date;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import com.dropflow.m2.messaging.event.M2Events;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Publication fiable, comme M1 : JSON persistant, messageId = eventId, puis attente de l'accusé du broker
 * (publisher confirm) et contrôle du retour « mandatory ». Un échec lève EventPublishException.
 */
@Component
public class EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(EventPublisher.class);

    /** En-tête lu par QuarantineRecoverer sans désérialiser le message. */
    public static final String HEADER_RAW_ORDER_ID = "x-raw-order-id";

    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;
    private final MessagingProperties properties;

    public EventPublisher(RabbitTemplate rabbitTemplate, ObjectMapper objectMapper, MessagingProperties properties) {
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public void webhookReceived(M2Events.WebhookReceived event) {
        publish(properties.routingKeys().webhookReceived(), event.eventId(), event.event(), event.correlationId(),
                event.timestamp(), event.rawOrderId(), event);
    }

    public void externalOrderImported(M2Events.ExternalOrderImported event) {
        publish(properties.routingKeys().orderImported(), event.eventId(), event.event(), event.correlationId(),
                event.timestamp(), event.importedOrderId(), event);
    }

    public void syncFailed(M2Events.WebhookSyncFailed event) {
        publish(properties.routingKeys().syncFailed(), event.eventId(), event.event(), event.correlationId(),
                event.timestamp(), event.rawOrderId(), event);
    }

    private void publish(String routingKey, String eventId, String eventName, String correlationId, Instant timestamp,
                         String rawOrderId, Object payload) {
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
        props.setTimestamp(Date.from(timestamp));
        props.setAppId("m2-integration-service");
        props.setCorrelationId(correlationId);
        props.setHeader("x-source", M2Events.SOURCE);
        props.setHeader(HEADER_RAW_ORDER_ID, rawOrderId);

        CorrelationData confirmation = new CorrelationData(eventId);
        try {
            rabbitTemplate.send(properties.exchange(), routingKey, new Message(body, props), confirmation);
            CorrelationData.Confirm confirm = confirmation.getFuture()
                    .get(properties.publishConfirmTimeout().toMillis(), TimeUnit.MILLISECONDS);
            if (!confirm.isAck()) {
                throw new EventPublishException("Publication refusée par le broker (nack) : " + confirm.getReason(), null);
            }
            if (confirmation.getReturned() != null) {
                throw new EventPublishException("Message non routable (aucune file liée) : routingKey=" + routingKey, null);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EventPublishException("Publication interrompue", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new EventPublishException("Publication non confirmée pour " + eventName + " (" + e.getClass().getSimpleName() + ")", e);
        }
        log.info("event=message_published type={} eventId={} exchange={} routingKey={} correlationId={}",
                eventName, eventId, properties.exchange(), routingKey, correlationId);
    }
}
