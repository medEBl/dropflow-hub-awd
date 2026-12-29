package com.dropflow.support.event;

import com.dropflow.support.notification.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;

/**
 * Turns a RabbitMQ message of any service into a {@link SystemEventLog} and saves it once.
 * <p>
 * The services do not use exactly the same envelope: M1, M2 and M3 send {@code event} and {@code timestamp},
 * M6 sends {@code eventType} and {@code occurredAt}, M4 has no {@code eventId}. This class accepts all of them,
 * so no service has to change its messages for M7.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EventRecorder {

    private static final TypeReference<Map<String, Object>> JSON_OBJECT = new TypeReference<>() {
    };
    /** Personal data of the final customer has no place in an audit log (M2's EXTERNAL_ORDER_IMPORTED carries it). */
    private static final Set<String> PERSONAL = Set.of("customerName", "customerPhone", "customerEmail", "shippingAddress");
    private static final String MASK = "***";

    private final SystemEventLogRepository repository;
    private final NotificationService notifications;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    /**
     * Unreadable message: rejected, RabbitMQ moves it to the queue's DLQ.
     * MongoDB down: the exception leaves the listener, which retries, then the message goes to the DLQ too.
     */
    public void record(Message message, EventSource source, EventLevel level) {
        String routingKey = message.getMessageProperties().getReceivedRoutingKey();
        Map<String, Object> body = parse(message, routingKey);

        String id = text(body, "eventId");
        if (id == null) {
            id = fingerprint(routingKey, message.getBody());
        }
        String type = firstText(body, "event", "eventType");
        Instant now = clock.instant();

        SystemEventLog event = SystemEventLog.builder()
                .id(id)
                .eventType(type != null ? type : routingKey)
                .source(source)
                .level(level)
                .routingKey(routingKey)
                .orderId(text(body, "orderId"))
                .merchantId(text(body, "merchantId"))
                .occurredAt(occurredAt(body, now))
                .receivedAt(now)
                .payload(masked(body))
                .build();
        try {
            repository.insert(event);
            log.info("Logged {} {} from {}", event.getEventType(), id, source);
        } catch (DuplicateKeyException alreadyLogged) {
            // RabbitMQ delivers "at least once": the second delivery of the same event is simply ignored
            log.info("Event {} already logged, ignored", id);
        }
        // Also after a duplicate: if the first try stopped between the two, the retry finishes the job
        notifications.notifyAbout(event);
    }

    private Map<String, Object> parse(Message message, String routingKey) {
        Map<String, Object> body;
        try {
            body = jsonMapper.readValue(message.getBody(), JSON_OBJECT);
        } catch (JacksonException e) {
            throw new AmqpRejectAndDontRequeueException("Message with key " + routingKey + " is not a JSON object", e);
        }
        if (body == null) {
            throw new AmqpRejectAndDontRequeueException("Message with key " + routingKey + " is empty");
        }
        return body;
    }

    private static Document masked(Map<String, Object> body) {
        Document payload = new Document(body);
        payload.replaceAll((key, value) -> value != null && PERSONAL.contains(key) ? MASK : value);
        return payload;
    }

    /** ISO-8601 text or epoch seconds (Jackson's two ways of writing an Instant); the reception time otherwise. */
    private static Instant occurredAt(Map<String, Object> body, Instant fallback) {
        String value = firstText(body, "timestamp", "occurredAt", "deliveredAt");
        if (value == null) {
            return fallback;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeException notIso) {
            try {
                return Instant.ofEpochMilli(new BigDecimal(value).movePointRight(3).longValue());
            } catch (NumberFormatException notANumber) {
                return fallback;
            }
        }
    }

    private static String firstText(Map<String, Object> body, String... fields) {
        for (String field : fields) {
            String value = text(body, field);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static String text(Map<String, Object> body, String field) {
        Object value = body.get(field);
        return value == null || value.toString().isBlank() ? null : value.toString();
    }

    /** Stable id for a message without eventId: the same message always gives the same id. */
    private static String fingerprint(String routingKey, byte[] body) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            sha256.update(String.valueOf(routingKey).getBytes(StandardCharsets.UTF_8));
            return "sha_" + HexFormat.of().formatHex(sha256.digest(body), 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
