package com.dropwear.m1.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.retry.support.RetryTemplate;

import com.dropwear.m1.config.M1Properties;
import com.dropwear.m1.domain.ProcessedOperation;
import com.dropwear.m1.messaging.consumer.IdempotentEventConsumer;
import com.dropwear.m1.messaging.event.OrderCancelledEvent;
import com.dropwear.m1.repository.IdempotencyStore;

/**
 * Comportement du pipeline des consommateurs RabbitMQ, sans broker (Mockito) :
 * ACK après traitement, doublons ignorés, messages invalides -> DLQ sans nouvelle tentative,
 * nouvelles tentatives sur erreur temporaire, DLQ après épuisement, erreur permanente -> DLQ immédiate.
 * Le comportement avec un vrai broker est couvert par {@code RabbitMqMessagingIT}.
 */
class IdempotentEventConsumerTest {

    private static final String QUEUE = "m1.orders.cancelled";
    private static final long TAG = 42L;

    private final MessagingProperties messaging = new MessagingProperties();
    private final M1Properties m1 = new M1Properties();
    private final IdempotencyStore store = mock(IdempotencyStore.class);
    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private final Channel channel = mock(Channel.class);
    private final ObjectMapper mapper = Jackson2ObjectMapperBuilder.json().build();
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private IdempotentEventConsumer consumer;
    private final List<Message> deadLettered = new ArrayList<>();
    private final List<String> deadLetterTargets = new ArrayList<>();

    @BeforeEach
    void setUp() throws IOException {
        messaging.getRetry().setMaxAttempts(3);
        messaging.getRetry().setInitialInterval(Duration.ofMillis(1));
        messaging.getRetry().setMaxInterval(Duration.ofMillis(5));
        RetryTemplate retry = new RabbitConfig().consumerRetryTemplate(messaging);
        consumer = new IdempotentEventConsumer(mapper, validator, store, retry, rabbit, messaging, m1);

        when(store.claim(anyString(), eq(ProcessedOperation.Kind.EVENT), any())).thenReturn(new IdempotencyStore.Acquired());
        // le broker confirme (ack) la republication dans la DLQ
        doAnswer(inv -> {
            deadLetterTargets.add(inv.getArgument(0) + "|" + inv.getArgument(1));
            deadLettered.add(inv.getArgument(2));
            CorrelationData correlation = inv.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbit).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    }

    private static Message message(String json) {
        MessageProperties props = new MessageProperties();
        props.setDeliveryTag(TAG);
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        props.setReceivedExchange("dropflow.events.topic");
        props.setReceivedRoutingKey("orders.cancelled");
        return new Message(json.getBytes(StandardCharsets.UTF_8), props);
    }

    private static final String VALID = """
            {"eventId":"evt_1","event":"ORDER_CANCELLED","source":"M3","orderId":"ord_9","reservationId":"res_7",
             "timestamp":"2026-11-12T09:15:00Z","unknownField":"ignored"}""";

    private void consume(Message message, IdempotentEventConsumer.EventHandler<OrderCancelledEvent> handler) {
        consumer.consume(message, channel, QUEUE, OrderCancelledEvent.NAME, OrderCancelledEvent.class, handler);
    }

    @Test
    void validMessageIsHandledThenAckedAfterTheBusinessOperation() throws IOException {
        List<String> order = new ArrayList<>();
        doAnswer(inv -> { order.add("ack"); return null; }).when(channel).basicAck(anyLong(), anyBoolean());
        consume(message(VALID), event -> order.add("handled:" + event.orderId() + ":" + event.reservationId()));

        assertThat(order).containsExactly("handled:ord_9:res_7", "ack");   // jamais d'ACK avant la fin du traitement
        verify(store).complete("evt:evt_1", null);
        verify(rabbit, never()).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    }

    @Test
    void duplicateEventIsAckedWithoutBeingProcessedAgain() throws IOException {
        when(store.claim(eq("evt:evt_1"), eq(ProcessedOperation.Kind.EVENT), any())).thenReturn(new IdempotencyStore.Completed(null));
        AtomicInteger calls = new AtomicInteger();
        consume(message(VALID), event -> calls.incrementAndGet());

        assertThat(calls).hasValue(0);
        verify(channel).basicAck(TAG, false);
        verify(rabbit, never()).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    }

    @Test
    void malformedJsonGoesStraightToTheDeadLetterQueueWithoutRetry() throws IOException {
        AtomicInteger calls = new AtomicInteger();
        consume(message("{ ceci n'est pas du json"), event -> calls.incrementAndGet());

        assertThat(calls).hasValue(0);
        assertDeadLettered("INVALID_PAYLOAD");
        verify(store, never()).claim(anyString(), any(), any());   // rien n'est « consommé » pour un message illisible
    }

    @Test
    void missingMandatoryFieldGoesToTheDeadLetterQueue() throws IOException {
        consume(message("{\"eventId\":\"evt_2\",\"event\":\"ORDER_CANCELLED\",\"source\":\"M3\"}"), event -> { });
        assertDeadLettered("INVALID_PAYLOAD");
    }

    @Test
    void unexpectedEventTypeGoesToTheDeadLetterQueue() throws IOException {
        consume(message("{\"eventId\":\"evt_3\",\"event\":\"SOMETHING_ELSE\",\"source\":\"M3\",\"orderId\":\"o\"}"), event -> { });
        assertDeadLettered("INVALID_PAYLOAD");
    }

    @Test
    void transientFailuresAreRetriedWithBackoffThenSucceed() throws IOException {
        AtomicInteger calls = new AtomicInteger();
        consume(message(VALID), event -> {
            if (calls.incrementAndGet() < 3) {
                throw new TransientProcessingException("MongoDB indisponible");
            }
        });

        assertThat(calls).hasValue(3);
        verify(store, times(2)).abandon("evt:evt_1");        // le claim est libéré entre deux tentatives
        verify(store).complete("evt:evt_1", null);
        verify(channel).basicAck(TAG, false);
        assertThat(deadLettered).isEmpty();
    }

    @Test
    void messageGoesToTheDeadLetterQueueOnceRetriesAreExhausted() throws IOException {
        AtomicInteger calls = new AtomicInteger();
        consume(message(VALID), event -> {
            calls.incrementAndGet();
            throw new IllegalStateException("panne persistante");
        });

        assertThat(calls).hasValue(3);                        // maxAttempts = 3
        assertDeadLettered("RETRIES_EXHAUSTED");
        verify(store, never()).complete(anyString(), any());   // pas marqué traité : un rejeu depuis la DLQ reste possible
    }

    @Test
    void permanentErrorIsNotRetried() throws IOException {
        AtomicInteger calls = new AtomicInteger();
        consume(message(VALID), event -> {
            calls.incrementAndGet();
            throw new PermanentProcessingException("référence inconnue");
        });

        assertThat(calls).hasValue(1);
        assertDeadLettered("PERMANENT_ERROR");
    }

    @Test
    void whenTheBrokerDoesNotConfirmTheDeadLetterPublishTheMessageIsNackedWithoutRequeue() throws IOException {
        doAnswer(inv -> {
            CorrelationData correlation = inv.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(false, "broker refuse"));
            return null;
        }).when(rabbit).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));

        consume(message("pas du json"), event -> { });

        verify(channel).basicNack(TAG, false, false);          // le DLX de la file prend le relais (aucune perte)
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
    }

    private void assertDeadLettered(String expectedFailureType) throws IOException {
        assertThat(deadLetterTargets).containsExactly("dropflow.events.dlx|m1.orders.cancelled.dlq");
        Message dead = deadLettered.get(0);
        assertThat(dead.getMessageProperties().getHeaders())
                .containsEntry("x-failure-type", expectedFailureType)
                .containsEntry("x-original-queue", QUEUE)
                .containsEntry("x-original-routing-key", "orders.cancelled")
                .containsKey("x-failure-reason");
        assertThat(dead.getMessageProperties().getDeliveryMode().name()).isEqualTo("PERSISTENT");
        ArgumentCaptor<Long> tag = ArgumentCaptor.forClass(Long.class);
        verify(channel).basicAck(tag.capture(), eq(false));    // l'original est acquitté une fois la copie confirmée en DLQ
        assertThat(tag.getValue()).isEqualTo(TAG);
    }
}
