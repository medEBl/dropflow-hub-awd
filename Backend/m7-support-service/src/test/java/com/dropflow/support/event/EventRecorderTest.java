package com.dropflow.support.event;

import com.dropflow.support.notification.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.dao.DuplicateKeyException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Every service has its own message format: each one must end up as the same kind of log line. */
class EventRecorderTest {

    private static final Instant NOW = Instant.parse("2026-12-25T18:00:00Z");

    private final SystemEventLogRepository repository = mock(SystemEventLogRepository.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private EventRecorder recorder;

    @BeforeEach
    void setUp() {
        recorder = new EventRecorder(repository, notifications, JsonMapper.builder().build(), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Message message(String routingKey, String json) {
        MessageProperties properties = new MessageProperties();
        properties.setReceivedRoutingKey(routingKey);
        return new Message(json.getBytes(StandardCharsets.UTF_8), properties);
    }

    private SystemEventLog saved(String routingKey, EventSource source, String json) {
        recorder.record(message(routingKey, json), source, EventLevel.INFO);
        ArgumentCaptor<SystemEventLog> captor = ArgumentCaptor.forClass(SystemEventLog.class);
        verify(repository, atLeastOnce()).insert(captor.capture());
        return captor.getValue();
    }

    @Test
    void readsTheTeamFormatOfM1M2M3() {
        SystemEventLog log = saved("orders.confirmed", EventSource.M3, """
                {"eventId":"evt_1","event":"ORDER_CONFIRMED","source":"M3","orderId":"99","merchantId":"mrc_007",
                 "codAmount":59.00,"timestamp":"2026-12-19T17:51:46.118017653Z"}""");

        assertThat(log.getId()).isEqualTo("evt_1");
        assertThat(log.getEventType()).isEqualTo("ORDER_CONFIRMED");
        assertThat(log.getSource()).isEqualTo(EventSource.M3);
        assertThat(log.getRoutingKey()).isEqualTo("orders.confirmed");
        assertThat(log.getOrderId()).isEqualTo("99");
        assertThat(log.getMerchantId()).isEqualTo("mrc_007");
        assertThat(log.getOccurredAt()).isEqualTo(Instant.parse("2026-12-19T17:51:46.118017653Z"));
        assertThat(log.getReceivedAt()).isEqualTo(NOW);
        assertThat(log.getPayload()).containsEntry("codAmount", 59.0);
    }

    @Test
    void readsTheFormatOfM6() {
        SystemEventLog log = saved("exchange.logged", EventSource.M6, """
                {"eventType":"EXCHANGE_LOGGED","eventId":"df72","occurredAt":"2026-12-10T22:24:21Z","exchangeId":9,
                 "orderId":"1","merchantId":"mrc_007","status":"APPROVED","actor":"admin1","reason":null}""");

        assertThat(log.getEventType()).isEqualTo("EXCHANGE_LOGGED");
        assertThat(log.getOccurredAt()).isEqualTo(Instant.parse("2026-12-10T22:24:21Z"));
        assertThat(log.getPayload()).containsEntry("status", "APPROVED").containsEntry("reason", null);
    }

    @Test
    void acceptsM4WithoutEventIdAndGivesTheSameIdToTheSameMessage() {
        String delivered = """
                {"event":"PARCEL_DELIVERED","orderId":42,"trackingNumber":"TRK1","deliveredAt":1798217400.5}""";
        SystemEventLog first = saved("shipment.delivered", EventSource.M4, delivered);
        SystemEventLog second = saved("shipment.delivered", EventSource.M4, delivered);
        SystemEventLog other = saved("shipment.delivered", EventSource.M4, delivered.replace("TRK1", "TRK2"));

        assertThat(first.getOrderId()).isEqualTo("42");
        assertThat(first.getOccurredAt()).isEqualTo(Instant.ofEpochMilli(1798217400500L));
        assertThat(first.getId()).startsWith("sha_").isEqualTo(second.getId()).isNotEqualTo(other.getId());
    }

    @Test
    void neverStoresTheCustomersPersonalData() {
        SystemEventLog log = saved("orders.imported", EventSource.M2, """
                {"eventId":"evt_2","event":"EXTERNAL_ORDER_IMPORTED","customerName":"Sami","customerPhone":"+21620000000",
                 "customerEmail":null,"shippingAddress":"1 rue X","shippingCity":"Tunis","timestamp":"2026-12-19T17:51:46Z"}""");

        assertThat(log.getPayload().toString()).doesNotContain("Sami", "+216", "rue X");
        assertThat(log.getPayload()).containsEntry("customerName", "***").containsEntry("shippingCity", "Tunis");
    }

    @Test
    void usesTheRoutingKeyAndTheCurrentTimeWhenTheMessageSaysNothing() {
        SystemEventLog log = saved("transactions.settled", EventSource.M5, "{\"timestamp\":\"yesterday\"}");

        assertThat(log.getEventType()).isEqualTo("transactions.settled");
        assertThat(log.getOccurredAt()).isEqualTo(NOW);
        assertThat(log.getOrderId()).isNull();
    }

    @Test
    void ignoresAnEventAlreadyLogged() {
        when(repository.insert(any(SystemEventLog.class))).thenThrow(new DuplicateKeyException("E11000"));

        assertThatCode(() -> recorder.record(message("stock.low", "{\"eventId\":\"evt_1\"}"), EventSource.M1, EventLevel.WARNING))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsWhatIsNotAJsonObject() {
        for (String body : new String[]{"not json", "[1,2]", "null", ""}) {
            assertThatThrownBy(() -> recorder.record(message("stock.low", body), EventSource.M1, EventLevel.INFO))
                    .as(body).isInstanceOf(AmqpRejectAndDontRequeueException.class);
        }
        verifyNoInteractions(repository);
    }
}
