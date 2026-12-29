package com.dropflow.support;

import com.dropflow.support.event.SystemEventLogRepository;
import com.dropflow.support.notification.Notification;
import com.dropflow.support.ticket.MarketingTicketRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import static com.dropflow.support.TestTokens.ADMIN;
import static com.dropflow.support.TestTokens.LOGISTICS;
import static com.dropflow.support.TestTokens.MERCHANT_1;
import static com.dropflow.support.TestTokens.MERCHANT_2;
import static com.dropflow.support.TestTokens.SUPPORT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The whole service with a real MongoDB and a real RabbitMQ (Docker; skipped when Docker is not running). */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class SupportServiceIntegrationTest {

    private static final String TEAM_EXCHANGE = "dropflow.events.topic";
    private static final String TICKETS = "/api/support/tickets";
    private static final String NOTIFICATIONS = "/api/support/notifications";

    @Container
    @ServiceConnection
    static MongoDBContainer mongo = new MongoDBContainer("mongo:7.0");

    @Container
    @ServiceConnection
    static RabbitMQContainer rabbit = new RabbitMQContainer("rabbitmq:3.13-management");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private RabbitTemplate rabbitTemplate;
    @Autowired
    private AmqpAdmin admin;
    @Autowired
    private SystemEventLogRepository events;
    @Autowired
    private MarketingTicketRepository tickets;
    @Autowired
    private MongoTemplate mongoTemplate;

    @BeforeEach
    void clean() {
        events.deleteAll();
        tickets.deleteAll();
        mongoTemplate.remove(new Query(), Notification.class);
    }

    /** Sent like the other services do: JSON bytes, no Java class. */
    private void send(String routingKey, String json) {
        Message message = MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                .setContentType(MediaType.APPLICATION_JSON_VALUE).build();
        rabbitTemplate.send(TEAM_EXCHANGE, routingKey, message);
    }

    private void waitForEvents(long expected) {
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(events.count()).isEqualTo(expected));
    }

    private static String event(String id, String type, String orderId) {
        return """
                {"eventId":"%s","event":"%s","orderId":"%s","merchantId":"mrc_007","timestamp":"2026-12-25T10:00:00Z"}"""
                .formatted(id, type, orderId);
    }

    @Test
    void everyEventOfEveryServiceIsLogged() throws Exception {
        send("stock.low", event("e1", "STOCK_LOW_ALERT", ""));
        send("webhooks.received", event("e2", "WEBHOOK_RECEIVED", ""));
        send("orders.imported", event("e3", "EXTERNAL_ORDER_IMPORTED", ""));
        send("webhooks.sync-failed", event("e4", "WEBHOOK_SYNC_FAILED", ""));
        send("orders.confirmed", event("e5", "ORDER_CONFIRMED", "7"));
        send("orders.cancelled", event("e6", "ORDER_CANCELLED", "8"));
        send("shipment.status.updated", "{\"event\":\"SHIPMENT_STATUS_UPDATED\",\"orderId\":7,\"status\":\"IN_TRANSIT\"}");
        send("shipment.failed", "{\"event\":\"SHIPMENT_STATUS_UPDATED\",\"orderId\":7,\"status\":\"FAILED\"}");
        send("transactions.settled", event("e9", "ORDER_SETTLED", "7"));
        send("exchange.logged", """
                {"eventType":"EXCHANGE_LOGGED","eventId":"e10","orderId":"7","status":"APPROVED","occurredAt":"2026-12-25T12:00:00Z"}""");
        waitForEvents(10);

        mvc.perform(get("/api/events/stats").with(ADMIN)).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(10))
                .andExpect(jsonPath("$.warnings").value(4))
                .andExpect(jsonPath("$.services", hasSize(6)))
                .andExpect(jsonPath("$.services[0].source").value("M1"))
                .andExpect(jsonPath("$.services[1].total").value(3))
                .andExpect(jsonPath("$.services[1].warnings").value(1))
                .andExpect(jsonPath("$.services[3].types[0].eventType").value("SHIPMENT_STATUS_UPDATED"))
                .andExpect(jsonPath("$.services[3].types[0].count").value(2))
                .andExpect(jsonPath("$.services[5].lastEventAt").value("2026-12-25T12:00:00Z"));

        // The history of one order, across services
        mvc.perform(get("/api/events?orderId=7").with(ADMIN)).andExpect(jsonPath("$.total").value(5));
        mvc.perform(get("/api/events?source=M2&level=WARNING").with(ADMIN))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].eventType").value("WEBHOOK_SYNC_FAILED"))
                .andExpect(jsonPath("$.items[0].payload.merchantId").value("mrc_007"));
        mvc.perform(get("/api/events?size=4&page=2").with(ADMIN))
                .andExpect(jsonPath("$.items", hasSize(2))).andExpect(jsonPath("$.total").value(10));
    }

    @Test
    void theSameEventTwiceIsLoggedOnceAndABadMessageGoesToTheDeadLetterQueue() {
        send("orders.confirmed", event("same", "ORDER_CONFIRMED", "7"));
        send("orders.confirmed", event("same", "ORDER_CONFIRMED", "7"));
        send("orders.confirmed", "this is not json");
        send("orders.confirmed", event("after", "ORDER_CONFIRMED", "8"));

        waitForEvents(2); // the bad message did not block the next one
        Message dead = rabbitTemplate.receive("m7.orders.confirmed.dlq", 10_000);
        assertThat(dead).isNotNull();
        assertThat(new String(dead.getBody(), StandardCharsets.UTF_8)).isEqualTo("this is not json");
        assertThat(events.count()).isEqualTo(2);
    }

    /** RabbitMQ closes the channel if M3 and M7 declare the same queue with different arguments. */
    @Test
    void queuesAreDeclaredExactlyLikeTheProducersDo() {
        for (String queue : new String[]{"m7.stock.low", "m7.webhooks.sync-failed", "m7.orders.confirmed", "m7.orders.cancelled"}) {
            String declared = admin.declareQueue(QueueBuilder.durable(queue).withArguments(Map.of(
                    "x-dead-letter-exchange", "dropflow.events.dlx", "x-dead-letter-routing-key", queue + ".dlq")).build());
            assertThat(declared).isEqualTo(queue);
        }
    }

    private ResultActions notificationsOf(RequestPostProcessor who) throws Exception {
        return mvc.perform(get(NOTIFICATIONS).with(who)).andExpect(status().isOk());
    }

    @Test
    void anEventNotifiesTheRightPeopleOnceAndEachOneReadsItAlone() throws Exception {
        send("orders.confirmed", event("n1", "ORDER_CONFIRMED", "7"));
        send("orders.confirmed", event("n1", "ORDER_CONFIRMED", "7"));
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> notificationsOf(LOGISTICS).andExpect(jsonPath("$.unread").value(1)));
        // M4 does not send the merchant: M7 finds it with the order
        send("shipment.delivered", "{\"event\":\"PARCEL_DELIVERED\",\"orderId\":7}");
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> notificationsOf(MERCHANT_1).andExpect(jsonPath("$.unread").value(2)));

        notificationsOf(MERCHANT_2).andExpect(jsonPath("$.items", hasSize(0))).andExpect(jsonPath("$.unread").value(0));
        String body = notificationsOf(MERCHANT_1)
                .andExpect(jsonPath("$.items[0].message").value("Commande #7 livrée"))
                .andExpect(jsonPath("$.items[0].targetId").value("7"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String id = body.replaceFirst("(?s).*?\"id\":\"([^\"]+)\".*", "$1");

        mvc.perform(put(NOTIFICATIONS + "/" + id + "/read").with(MERCHANT_2)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("https://dropflow-hub.local/problems/notification-not-found"));
        mvc.perform(put(NOTIFICATIONS + "/" + id + "/read").with(MERCHANT_1)).andExpect(status().isNoContent());
        notificationsOf(MERCHANT_1).andExpect(jsonPath("$.unread").value(1)).andExpect(jsonPath("$.items[0].read").value(true));
        mvc.perform(put(NOTIFICATIONS + "/read").with(MERCHANT_1)).andExpect(status().isNoContent());
        notificationsOf(MERCHANT_1).andExpect(jsonPath("$.unread").value(0));
        notificationsOf(LOGISTICS).andExpect(jsonPath("$.unread").value(1));
    }

    @Test
    void aConnectedBrowserReceivesTheAnswerToItsQuestionLive() throws Exception {
        String id = createTicket(MERCHANT_1, "");
        notificationsOf(SUPPORT).andExpect(jsonPath("$.items[0].targetId").value(id));

        MvcResult mine = mvc.perform(get(NOTIFICATIONS + "/stream").with(MERCHANT_1)).andReturn();
        MvcResult other = mvc.perform(get(NOTIFICATIONS + "/stream").with(MERCHANT_2)).andReturn();
        reply(id, SUPPORT).andExpect(status().isOk());

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(mine.getResponse().getContentAsString(StandardCharsets.UTF_8))
                        .contains("event:ready").contains("event:notification").contains("Un conseiller a répondu : Few sales"));
        assertThat(other.getResponse().getContentAsString()).contains("event:ready").doesNotContain("event:notification");
    }

    @Test
    void aDeletedQuestionLeavesNoNotification() throws Exception {
        String id = createTicket(MERCHANT_1, "");
        notificationsOf(SUPPORT).andExpect(jsonPath("$.unread").value(1));
        mvc.perform(delete(TICKETS + "/" + id).with(MERCHANT_1)).andExpect(status().isNoContent());
        notificationsOf(SUPPORT).andExpect(jsonPath("$.unread").value(0));
    }

    private String createTicket(RequestPostProcessor who, String extra) throws Exception {
        String location = mvc.perform(post(TICKETS).with(who).contentType(MediaType.APPLICATION_JSON).content("""
                        {"platform":"TIKTOK","subject":"Few sales","message":"2000 clicks, 3 orders","dailyBudget":50.5%s}""".formatted(extra)))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        return location.substring(location.lastIndexOf('/') + 1);
    }

    private ResultActions reply(String id, RequestPostProcessor who) throws Exception {
        return mvc.perform(put(TICKETS + "/" + id + "/reply").with(who).contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Show the price first\"}"));
    }

    @Test
    void aTicketFromTheQuestionToTheEnd() throws Exception {
        // merchantId in the body is ignored: a merchant cannot open a ticket for someone else
        String id = createTicket(MERCHANT_1, ",\"merchantId\":\"mrc_999\"");
        mvc.perform(get(TICKETS + "/" + id).with(MERCHANT_1))
                .andExpect(jsonPath("$.merchantId").value("mrc_007"))
                .andExpect(jsonPath("$.createdBy").value("merchant1"))
                .andExpect(jsonPath("$.dailyBudget").value(50.5))
                .andExpect(jsonPath("$.status").value("OPEN"));

        reply(id, SUPPORT).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.replies[0].author").value("support1"));

        mvc.perform(put(TICKETS + "/" + id + "/close").with(MERCHANT_1)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED")).andExpect(jsonPath("$.closedBy").value("merchant1"));
        reply(id, SUPPORT).andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://dropflow-hub.local/problems/ticket-closed"));
        reply("unknown", SUPPORT).andExpect(status().isNotFound());
    }

    @Test
    void aQuestionIsEditedAndDeletedByItsMerchantUntilSomeoneAnswers() throws Exception {
        String id = createTicket(MERCHANT_1, "");
        String edit = "{\"platform\":\"TIKTOK\",\"subject\":\"No sales\",\"message\":\"What now?\"}";

        mvc.perform(put(TICKETS + "/" + id).with(MERCHANT_1).contentType(MediaType.APPLICATION_JSON).content(edit))
                .andExpect(status().isOk()).andExpect(jsonPath("$.subject").value("No sales"));
        mvc.perform(put(TICKETS + "/" + id).with(MERCHANT_2).contentType(MediaType.APPLICATION_JSON).content(edit))
                .andExpect(status().isNotFound());
        mvc.perform(put(TICKETS + "/" + id).with(SUPPORT).contentType(MediaType.APPLICATION_JSON).content(edit))
                .andExpect(status().isForbidden());
        mvc.perform(delete(TICKETS + "/" + id).with(MERCHANT_2)).andExpect(status().isNotFound());

        reply(id, SUPPORT).andExpect(status().isOk());
        mvc.perform(delete(TICKETS + "/" + id).with(MERCHANT_1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://dropflow-hub.local/problems/ticket-answered"));

        String mistake = createTicket(MERCHANT_1, "");
        mvc.perform(delete(TICKETS + "/" + mistake).with(MERCHANT_1)).andExpect(status().isNoContent());
        mvc.perform(get(TICKETS + "/" + mistake).with(MERCHANT_1)).andExpect(status().isNotFound());
    }

    @Test
    void aMerchantOnlySeesItsOwnTickets() throws Exception {
        String mine = createTicket(MERCHANT_1, "");
        createTicket(MERCHANT_2, "");
        createTicket(ADMIN, ",\"merchantId\":\"mrc_008\"");

        mvc.perform(get(TICKETS).with(SUPPORT)).andExpect(jsonPath("$", hasSize(3)));
        mvc.perform(get(TICKETS).with(MERCHANT_1)).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get(TICKETS + "?merchantId=mrc_007").with(MERCHANT_2)).andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].merchantId").value("mrc_008"));
        mvc.perform(get(TICKETS + "?status=ANSWERED").with(SUPPORT)).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get(TICKETS + "/" + mine).with(MERCHANT_2)).andExpect(status().isNotFound());
        mvc.perform(put(TICKETS + "/" + mine + "/close").with(MERCHANT_2)).andExpect(status().isNotFound());

        // An admin has no shop of its own: it must say which one
        mvc.perform(post(TICKETS).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"platform\":\"TIKTOK\",\"subject\":\"a\",\"message\":\"b\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.merchantId").exists());
    }
}
