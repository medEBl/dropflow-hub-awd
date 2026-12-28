package com.dropflow.echangesservice.event;

import com.dropflow.echangesservice.repository.ExchangeRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full path to a real RabbitMQ (Docker, via Testcontainers): HTTP call, database commit, message on
 * {@code dropflow.events.topic}, read back from a queue bound like a consumer would. Skipped when Docker is not running.
 * Uses the "mock" profile so the M3/M1 checks answer locally.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = "server.port=18187")
@AutoConfigureMockMvc
@ActiveProfiles("mock")
@Testcontainers(disabledWithoutDocker = true)
class RabbitEventsIntegrationTest {

    private static final String QUEUE = "test.m6-events";

    @Container
    @ServiceConnection
    static RabbitMQContainer rabbit = new RabbitMQContainer("rabbitmq:4-management");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private AmqpAdmin admin;

    @Autowired
    private TopicExchange exchangesTopic;

    @Autowired
    private ExchangeRequestRepository repository;

    private final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach
    void bindQueueAndClean() {
        repository.deleteAll();
        // The name is written out on purpose: M1, M2 and M3 use this exact exchange
        assertThat(exchangesTopic.getName()).isEqualTo("dropflow.events.topic");
        Queue queue = new Queue(QUEUE, true, false, false); // RabbitMQ 4 refuses transient shared queues
        admin.declareQueue(queue);
        admin.declareBinding(BindingBuilder.bind(queue).to(exchangesTopic).with("exchange.#"));
        admin.purgeQueue(QUEUE, false);
    }

    private ResultActions create(String orderId, String replacementId) throws Exception {
        return mvc.perform(post("/api/exchanges").contentType(MediaType.APPLICATION_JSON).content("""
                {"orderId":"%s","productId":"prd_tshirt_m","merchantId":"mrc_007","requestedBy":"agt_call_07",
                 "reason":"WRONG_SIZE","quantity":1,"replacementProductId":"%s"}""".formatted(orderId, replacementId)));
    }

    private long idOf(ResultActions result) {
        String location = result.andReturn().getResponse().getHeader("Location");
        return Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
    }

    private Message next() {
        Message message = rabbitTemplate.receive(QUEUE, 5000);
        assertThat(message).as("a message on " + QUEUE).isNotNull();
        return message;
    }

    private JsonNode body(Message message) {
        return json.readTree(new String(message.getBody(), StandardCharsets.UTF_8));
    }

    @Test
    void fullLifecycleIsPublishedInOrder() throws Exception {
        long id = idOf(create("ord_rabbit_1", "prd_tshirt_l").andExpect(status().isCreated()));
        mvc.perform(post("/api/exchanges/{id}/inspect", id).contentType(MediaType.APPLICATION_JSON).content("""
                {"inspectorAgentId":"agt_log_03","itemCondition":"INTACT_OPENED","restockEligible":true}"""))
                .andExpect(status().isCreated());
        mvc.perform(put("/api/exchanges/{id}/approve", id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"decidedBy\":\"adm_01\",\"comment\":\"ok\"}")).andExpect(status().isOk());

        Message created = next();
        assertThat(created.getMessageProperties().getReceivedRoutingKey()).isEqualTo("exchange.logged");
        assertThat(body(created).get("status").asString()).isEqualTo("PENDING_VERIFICATION");

        assertThat(body(next()).get("status").asString()).isEqualTo("INSPECTED");

        Message approved = next();
        assertThat(approved.getMessageProperties().getReceivedRoutingKey()).isEqualTo("exchange.approved");
        assertThat(approved.getMessageProperties().getContentType()).isEqualTo("application/json");
        assertThat(approved.getMessageProperties().getHeaders()).containsEntry("__TypeId__", "EXCHANGE_APPROVED");
        JsonNode payload = body(approved);
        assertThat(approved.getMessageProperties().getMessageId()).isEqualTo(payload.get("eventId").asString());
        assertThat(payload.get("eventType").asString()).isEqualTo("EXCHANGE_APPROVED");
        assertThat(payload.get("exchangeId").asLong()).isEqualTo(id);
        assertThat(payload.get("orderId").asString()).isEqualTo("ord_rabbit_1");
        assertThat(payload.get("replacementProductId").asString()).isEqualTo("prd_tshirt_l");
        assertThat(payload.get("restock").asBoolean()).isTrue();
        assertThat(payload.get("itemCondition").asString()).isEqualTo("INTACT_OPENED");
        assertThat(payload.get("occurredAt").asString()).matches("\\d{4}-\\d{2}-\\d{2}T.*Z");

        Message logged = next();
        assertThat(logged.getMessageProperties().getHeaders()).containsEntry("__TypeId__", "EXCHANGE_LOGGED");
        assertThat(body(logged).get("status").asString()).isEqualTo("APPROVED");
        assertThat(body(logged).get("actor").asString()).isEqualTo("adm_01");

        assertThat(rabbitTemplate.receive(QUEUE, 500)).isNull();
    }

    @Test
    void refusedRequestsPublishNothing() throws Exception {
        create("ord_shipped_1", "prd_tshirt_m").andExpect(status().isBadRequest());

        long id = idOf(create("ord_rabbit_2", "prd_oos_xl").andExpect(status().isCreated()));
        next(); // created
        mvc.perform(post("/api/exchanges/{id}/inspect", id).contentType(MediaType.APPLICATION_JSON).content("""
                {"inspectorAgentId":"agt_log_03","itemCondition":"INTACT_SEALED","restockEligible":true}"""))
                .andExpect(status().isCreated());
        next(); // inspected
        mvc.perform(put("/api/exchanges/{id}/approve", id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"decidedBy\":\"adm_01\"}")).andExpect(status().isConflict());

        assertThat(rabbitTemplate.receive(QUEUE, 1000)).as("no event for a 400 or a 409").isNull();
    }
}
