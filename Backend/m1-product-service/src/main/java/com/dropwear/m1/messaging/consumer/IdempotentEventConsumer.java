package com.dropwear.m1.messaging.consumer;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Component;

import com.dropwear.m1.config.M1Properties;
import com.dropwear.m1.domain.ProcessedOperation;
import com.dropwear.m1.messaging.InvalidMessageException;
import com.dropwear.m1.messaging.MessagingProperties;
import com.dropwear.m1.messaging.PermanentProcessingException;
import com.dropwear.m1.messaging.TransientProcessingException;
import com.dropwear.m1.messaging.event.InboundEvent;
import com.dropwear.m1.repository.IdempotencyStore;

/**
 * Pipeline commun des consommateurs RabbitMQ de M1 (ACK MANUEL) :
 *
 * <ol>
 *   <li>validation du message (JSON, champs obligatoires, type d'événement) -&gt; invalide : dead-letter, sans nouvelle tentative ;</li>
 *   <li>claim d'idempotence persistant sur {@code evt:<eventId>} -&gt; déjà traité : ACK sans retraiter ;</li>
 *   <li>traitement métier, avec nouvelles tentatives à backoff exponentiel pour les erreurs TEMPORAIRES uniquement ;</li>
 *   <li>marquage DONE puis seulement alors {@code basicAck} : jamais d'accusé avant la fin de l'opération ;</li>
 *   <li>erreur permanente ou tentatives épuisées : republication dans la DLQ avec le motif, puis ACK de l'original
 *       (si la republication échoue, {@code basicNack(requeue=false)} laisse le broker router vers la DLQ).</li>
 * </ol>
 */
@Component
public class IdempotentEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(IdempotentEventConsumer.class);

    public enum Outcome { PROCESSED, DUPLICATE }

    @FunctionalInterface
    public interface EventHandler<T> {
        void handle(T event);
    }

    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final IdempotencyStore idempotencyStore;
    private final RetryTemplate retryTemplate;
    private final RabbitTemplate rabbitTemplate;
    private final MessagingProperties messagingProperties;
    private final M1Properties m1Properties;

    public IdempotentEventConsumer(ObjectMapper objectMapper, Validator validator, IdempotencyStore idempotencyStore,
                                   RetryTemplate consumerRetryTemplate, RabbitTemplate rabbitTemplate,
                                   MessagingProperties messagingProperties, M1Properties m1Properties) {
        this.objectMapper = objectMapper;
        this.validator = validator;
        this.idempotencyStore = idempotencyStore;
        this.retryTemplate = consumerRetryTemplate;
        this.rabbitTemplate = rabbitTemplate;
        this.messagingProperties = messagingProperties;
        this.m1Properties = m1Properties;
    }

    public <T extends InboundEvent> void consume(Message message, Channel channel, String queueName,
                                                 String expectedEvent, Class<T> type, EventHandler<T> handler) {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();

        T event;
        try {
            event = parse(message, expectedEvent, type);
        } catch (InvalidMessageException invalid) {
            log.warn("event=message_invalid queue={} reason=\"{}\" action=dead_letter", queueName, invalid.getMessage());
            deadLetter(message, channel, queueName, "INVALID_PAYLOAD", invalid);
            return;
        }

        String key = "evt:" + event.eventId();
        MDC.put("eventId", event.eventId());
        MDC.put("correlationId", event.correlationId() != null ? event.correlationId() : event.eventId());
        try {
            Outcome outcome = retryTemplate.execute(context -> {
                if (context.getRetryCount() > 0) {
                    log.warn("event=message_retry eventId={} attempt={} lastError={}", event.eventId(),
                            context.getRetryCount() + 1, context.getLastThrowable() != null
                                    ? context.getLastThrowable().getClass().getSimpleName() : "n/a");
                }
                return processOnce(key, event, handler);
            });
            ack(channel, deliveryTag, event.eventId());
            log.info("event=message_processed type={} eventId={} outcome={}", event.event(), event.eventId(), outcome);
        } catch (InvalidMessageException | PermanentProcessingException permanent) {
            log.error("event=message_failed eventId={} failureType=PERMANENT_ERROR reason=\"{}\" action=dead_letter",
                    event.eventId(), permanent.getMessage());
            deadLetter(message, channel, queueName, "PERMANENT_ERROR", permanent);
        } catch (RuntimeException exhausted) {
            log.error("event=message_failed eventId={} failureType=RETRIES_EXHAUSTED attempts={} reason=\"{}\" action=dead_letter",
                    event.eventId(), messagingProperties.getRetry().getMaxAttempts(), exhausted.toString());
            deadLetter(message, channel, queueName, "RETRIES_EXHAUSTED", exhausted);
        } finally {
            MDC.remove("eventId");
            MDC.remove("correlationId");
        }
    }

    private <T extends InboundEvent> Outcome processOnce(String key, T event, EventHandler<T> handler) {
        IdempotencyStore.Claim claim = idempotencyStore.claim(key, ProcessedOperation.Kind.EVENT,
                m1Properties.getIdempotency().getLease());
        if (claim instanceof IdempotencyStore.Completed) {
            log.info("event=message_duplicate eventId={} action=ack_without_processing", event.eventId());
            return Outcome.DUPLICATE;
        }
        if (claim instanceof IdempotencyStore.InProgress) {
            throw new TransientProcessingException("Événement " + event.eventId() + " en cours de traitement ailleurs");
        }
        try {
            handler.handle(event);
            idempotencyStore.complete(key, null);
            return Outcome.PROCESSED;
        } catch (RuntimeException failure) {
            // Libère le claim : la tentative suivante (ou un rejeu depuis la DLQ) pourra retraiter l'événement.
            try {
                idempotencyStore.abandon(key);
            } catch (RuntimeException abandonFailure) {
                log.error("event=idempotency_abandon_failed eventId={} reason={}", event.eventId(), abandonFailure.toString());
            }
            throw failure;
        }
    }

    private <T extends InboundEvent> T parse(Message message, String expectedEvent, Class<T> type) {
        byte[] body = message.getBody();
        if (body == null || body.length == 0) {
            throw new InvalidMessageException("corps du message vide");
        }
        T event;
        try {
            event = objectMapper.readValue(body, type);
        } catch (IOException e) {
            throw new InvalidMessageException("JSON illisible ou incompatible : " + e.getMessage(), e);
        }
        if (event == null) {
            throw new InvalidMessageException("corps JSON nul");
        }
        Set<ConstraintViolation<T>> violations = validator.validate(event);
        if (!violations.isEmpty()) {
            String detail = violations.stream()
                    .map(v -> v.getPropertyPath() + " " + v.getMessage())
                    .sorted()
                    .collect(Collectors.joining(", "));
            throw new InvalidMessageException("champs invalides : " + detail);
        }
        if (!expectedEvent.equals(event.event())) {
            throw new InvalidMessageException("type d'événement inattendu : " + event.event() + " (attendu " + expectedEvent + ")");
        }
        return event;
    }

    private void ack(Channel channel, long deliveryTag, String eventId) {
        try {
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            // Le message sera redélivré : l'idempotence garantit qu'il ne sera pas retraité.
            log.warn("event=ack_failed eventId={} reason={} action=redelivery_expected", eventId, e.toString());
        }
    }

    private void deadLetter(Message message, Channel channel, String queueName, String failureType, Throwable cause) {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        String dlqKey = MessagingProperties.deadLetterQueueOf(queueName);
        try {
            MessageProperties original = message.getMessageProperties();
            MessageProperties props = new MessageProperties();
            props.setContentType(original.getContentType());
            props.setContentEncoding(original.getContentEncoding());
            props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            props.setMessageId(original.getMessageId());
            props.setCorrelationId(original.getCorrelationId());
            Map<String, Object> headers = new HashMap<>(original.getHeaders());
            headers.put("x-failure-type", failureType);
            headers.put("x-failure-reason", truncate(String.valueOf(cause), 500));
            headers.put("x-original-queue", queueName);
            headers.put("x-original-exchange", original.getReceivedExchange());
            headers.put("x-original-routing-key", original.getReceivedRoutingKey());
            headers.put("x-failed-by", "m1-product-service");
            headers.forEach(props::setHeader);

            CorrelationData confirmation = new CorrelationData();
            rabbitTemplate.send(messagingProperties.getDeadLetterExchange(), dlqKey,
                    new Message(message.getBody(), props), confirmation);
            CorrelationData.Confirm confirm = confirmation.getFuture()
                    .get(messagingProperties.getPublishConfirmTimeout().toMillis(), TimeUnit.MILLISECONDS);
            if (!confirm.isAck() || confirmation.getReturned() != null) {
                throw new IllegalStateException("republication DLQ non confirmée : " + confirm.getReason());
            }
            channel.basicAck(deliveryTag, false);
            log.warn("event=message_dead_lettered queue={} dlq={} failureType={}", queueName, dlqKey, failureType);
        } catch (Exception publishFailure) {
            if (publishFailure instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.error("event=dead_letter_publish_failed queue={} reason={} action=nack_requeue_false_broker_dlx",
                    queueName, publishFailure.toString());
            try {
                // Repli : le DLX déclaré sur la file route le message vers la DLQ.
                channel.basicNack(deliveryTag, false, false);
            } catch (Exception nackFailure) {
                log.error("event=nack_failed queue={} reason={} action=redelivery_expected", queueName, nackFailure.toString());
            }
        }
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
