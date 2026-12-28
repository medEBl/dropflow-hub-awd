package tn.esprit.autoloc.transactionservice.config;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import tools.jackson.databind.json.JsonMapper;
import tn.esprit.autoloc.transactionservice.dto.ParcelDeliveredEvent;
import tn.esprit.autoloc.transactionservice.dto.ProfitCreditedEvent;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class RabbitMQConfigTest {

    private final RabbitMQConfig config = new RabbitMQConfig();

    @Test
    void parcelsQueueListensToTheTeamAndM4ExchangesAndHasARetryAndADeadLetterQueue() {
        Declarables topology = config.rabbitTopology();
        Map<String, Queue> queues = topology.getDeclarablesByType(Queue.class).stream()
                .collect(Collectors.toMap(Queue::getName, Function.identity()));

        Queue parcels = queues.get("dropflow.parcels.delivered");
        assertTrue(parcels.isDurable());
        assertEquals("dropflow.events.dlx", parcels.getArguments().get("x-dead-letter-exchange"));
        assertEquals("dropflow.parcels.delivered.dlq", parcels.getArguments().get("x-dead-letter-routing-key"));

        Queue retry = queues.get("dropflow.parcels.delivered.retry");
        assertEquals(30_000, retry.getArguments().get("x-message-ttl"));
        assertEquals("", retry.getArguments().get("x-dead-letter-exchange"));
        assertEquals("dropflow.parcels.delivered", retry.getArguments().get("x-dead-letter-routing-key"));

        assertEquals(Set.of("dropflow.events.topic", "dropflow.events"),
                topology.getDeclarablesByType(Binding.class).stream()
                        .filter(binding -> "shipment.delivered".equals(binding.getRoutingKey()))
                        .map(Binding::getExchange).collect(Collectors.toSet()));
    }

    @Test
    void readsM4sMessageWhateverItsJavaTypeHeader() {
        MessageProperties properties = new MessageProperties();
        properties.setContentType("application/json");
        properties.setHeader("__TypeId__", "com.dropflow.m4.event.ParcelDeliveredEvent");
        properties.setInferredArgumentType(ParcelDeliveredEvent.class);
        String json = """
                {"event":"PARCEL_DELIVERED","orderId":1042,"trackingNumber":"TRK-1","codCollected":129.00,
                 "deliveredAt":"2026-12-20T10:00:00Z"}""";

        var event = (ParcelDeliveredEvent) config.rabbitMessageConverter(JsonMapper.builder().build())
                .fromMessage(new Message(json.getBytes(StandardCharsets.UTF_8), properties));

        assertEquals(1042L, event.orderId());
        assertEquals(new BigDecimal("129.00"), event.codCollected());
        assertEquals(Instant.parse("2026-12-20T10:00:00Z"), event.deliveredAt());
    }

    @Test
    void profitCreditedFollowsTheContractWithM7() {
        var message = config.rabbitMessageConverter(JsonMapper.builder().build()).toMessage(
                ProfitCreditedEvent.of(1042L, "mrc_007", new BigDecimal("50.00"), new BigDecimal("350.00")),
                new MessageProperties());
        String json = new String(message.getBody(), StandardCharsets.UTF_8);

        assertTrue(json.contains("\"eventId\":\"m5-profit-1042\""), json);
        assertTrue(json.contains("\"event\":\"PROFIT_CREDITED\""), json);
        assertTrue(json.contains("\"merchantId\":\"mrc_007\""), json);
        assertTrue(json.contains("\"netProfitAdded\":50.00"), json);
        assertTrue(json.contains("\"newAvailableBalance\":350.00"), json);
        assertTrue(json.matches(".*\"timestamp\":\"\\d{4}-.*"), json);
    }

    @Test
    void configuresRetriesBeforeRejectedMessagesAreDeadLettered() throws IOException {
        Properties properties = new Properties();
        try (var stream = getClass().getClassLoader().getResourceAsStream("application.properties")) {
            assertNotNull(stream);
            properties.load(stream);
        }

        assertEquals("simple", properties.getProperty("spring.rabbitmq.listener.type"));
        assertEquals("true", properties.getProperty("spring.rabbitmq.listener.simple.retry.enabled"));
        assertEquals("3", properties.getProperty("spring.rabbitmq.listener.simple.retry.max-attempts"));
        assertEquals("auto", properties.getProperty("spring.rabbitmq.listener.simple.acknowledge-mode"));
        assertEquals("false", properties.getProperty("spring.rabbitmq.listener.simple.default-requeue-rejected"));
        assertNotNull(properties.getProperty("spring.rabbitmq.password"));
        assertFalse(properties.getProperty("spring.rabbitmq.password").isBlank());
        assertEquals("${RABBITMQ_VIRTUAL_HOST:/}", properties.getProperty("spring.rabbitmq.virtual-host"));
    }
}
