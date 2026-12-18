package com.dropwear.m1.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import com.dropwear.m1.domain.MovementType;
import com.dropwear.m1.domain.ProcessedOperation;
import com.dropwear.m1.domain.ProductVariant;
import com.dropwear.m1.domain.ReservationStatus;
import com.dropwear.m1.domain.StockDeduction;
import com.dropwear.m1.domain.StockMovement;
import com.dropwear.m1.domain.StockReservation;
import com.dropwear.m1.messaging.event.OrderCancelledEvent;
import com.dropwear.m1.messaging.event.StockLowAlertEvent;
import com.dropwear.m1.support.AbstractIntegrationTest;
import com.dropwear.m1.support.TestInfrastructure;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

/** Communication asynchrone M1 <-> RabbitMQ RÉEL (Testcontainers) : topologie, publication, consommation, retry, DLQ, idempotence. */
class RabbitMqMessagingIT extends AbstractIntegrationTest {

    private static final String SKU = "WATCH-BLK-PRO";

    @Autowired RabbitTemplate rabbit;
    @Autowired RabbitListenerEndpointRegistry listeners;
    @Autowired MessagingProperties messagingProperties;

    // ------------------------------------------------------------------------------------------ utilitaires

    private void publish(String routingKey, String payload) {
        MessageProperties props = new MessageProperties();
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        rabbit.send(EXCHANGE, routingKey, new Message(payload.getBytes(StandardCharsets.UTF_8), props));
    }

    private static String orderCancelled(String eventId, String orderId, String reservationId) {
        return """
                {"eventId":"%s","event":"ORDER_CANCELLED","source":"M3","orderId":"%s",%s
                 "reason":"client injoignable","timestamp":"2026-11-12T09:15:00Z","correlationId":"cor_test"}"""
                .formatted(eventId, orderId, reservationId == null ? "" : "\"reservationId\":\"" + reservationId + "\",");
    }

    private JsonNode management(String path) throws Exception {
        String credentials = TestInfrastructure.rabbitAdminUser() + ":" + TestInfrastructure.rabbitAdminPassword();
        HttpRequest request = HttpRequest.newBuilder(URI.create(TestInfrastructure.rabbitManagementUrl() + path))
                .header("Authorization", "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8)))
                .GET().build();
        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(path).isEqualTo(200);
        return json.readTree(response.body());
    }

    private int messageCount(String queue) {
        var info = amqpAdmin.getQueueInfo(queue);
        return info == null ? -1 : info.getMessageCount();
    }

    private void deduct(String productId, String orderId, int qty) throws Exception {
        mvc.perform(put("/api/products/" + productId + "/deduct").with(service()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":\"%s\",\"variantSku\":\"%s\",\"quantity\":%d}".formatted(orderId, SKU, qty)))
                .andExpect(status().isOk());
    }

    private String reserve(String productId, String merchantId, int qty) throws Exception {
        var result = mvc.perform(post("/api/products/" + productId + "/reserve").with(merchant(merchantId))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"variantSku\":\"%s\",\"reservedQty\":%d}".formatted(SKU, qty))).andReturn();
        assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()).isEqualTo(201);
        return body(result).get("reservationId").asText();
    }

    // ------------------------------------------------------------------------------------------ topologie

    @Test
    @DisplayName("Topologie : échange topic durable, files durables liées par routing key, DLX/DLQ déclarés")
    void topologyIsDeclaredDurableWithDeadLettering() throws Exception {
        JsonNode exchange = management("/api/exchanges/%2F/" + EXCHANGE);
        assertThat(exchange.get("type").asText()).isEqualTo("topic");
        assertThat(exchange.get("durable").asBoolean()).isTrue();
        JsonNode dlx = management("/api/exchanges/%2F/" + DLX);
        assertThat(dlx.get("type").asText()).isEqualTo("direct");
        assertThat(dlx.get("durable").asBoolean()).isTrue();

        for (String queue : new String[] {Q_ORDER_CANCELLED, Q_M7_STOCK_LOW}) {
            JsonNode q = management("/api/queues/%2F/" + queue);
            assertThat(q.get("durable").asBoolean()).as(queue).isTrue();
            assertThat(q.get("arguments").get("x-dead-letter-exchange").asText()).isEqualTo(DLX);
            assertThat(q.get("arguments").get("x-dead-letter-routing-key").asText()).isEqualTo(queue + ".dlq");
            assertThat(management("/api/queues/%2F/" + queue + ".dlq").get("durable").asBoolean()).as(queue + ".dlq").isTrue();
        }
        JsonNode bindings = management("/api/queues/%2F/" + Q_M7_STOCK_LOW + "/bindings");
        assertThat(bindings).anySatisfy(b -> {
            assertThat(b.get("source").asText()).isEqualTo(EXCHANGE);
            assertThat(b.get("routing_key").asText()).isEqualTo("stock.low");
        });
        assertThat(management("/api/queues/%2F/" + Q_ORDER_CANCELLED + "/bindings")).anySatisfy(b -> {
            assertThat(b.get("source").asText()).isEqualTo(EXCHANGE);
            assertThat(b.get("routing_key").asText()).isEqualTo("orders.cancelled");
        });
    }

    // ------------------------------------------------------------------------------------------ publication STOCK_LOW_ALERT

    @Test
    @DisplayName("STOCK_LOW_ALERT : publié UNE fois au franchissement du seuil, réarmé après réapprovisionnement")
    void stockLowAlertIsPublishedOnTransitionOnly() throws Exception {
        String id = createProduct("sup_1", SKU, 12, 10);

        reserve(id, "merch_1", 1);                                         // 11 disponibles : au-dessus du seuil
        assertThat(rabbit.receive(Q_M7_STOCK_LOW, 1500)).as("pas d'alerte au-dessus du seuil").isNull();

        reserve(id, "merch_2", 2);                                         // 9 <= 10 : franchissement
        Message alert = rabbit.receive(Q_M7_STOCK_LOW, 10_000);
        assertThat(alert).as("alerte reçue par M7").isNotNull();

        JsonNode payload = json.readTree(alert.getBody());
        assertThat(payload.get("event").asText()).isEqualTo(StockLowAlertEvent.NAME);
        assertThat(payload.get("source").asText()).isEqualTo("M1");
        assertThat(payload.get("productId").asText()).isEqualTo(id);
        assertThat(payload.get("variantSku").asText()).isEqualTo(SKU);
        assertThat(payload.get("remainingSharedStock").asInt()).isEqualTo(9);
        assertThat(payload.get("eventId").asText()).startsWith("evt_");
        assertThat(payload.get("timestamp").asText()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}.*");
        MessageProperties props = alert.getMessageProperties();
        assertThat(props.getReceivedDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
        assertThat(props.getContentType()).isEqualTo(MessageProperties.CONTENT_TYPE_JSON);
        assertThat(props.getMessageId()).isEqualTo(payload.get("eventId").asText());
        assertThat(props.getReceivedExchange()).isEqualTo(EXCHANGE);
        assertThat(props.getReceivedRoutingKey()).isEqualTo("stock.low");

        reserve(id, "merch_3", 1);                                         // 8 : toujours bas -> PAS de nouvelle alerte
        assertThat(rabbit.receive(Q_M7_STOCK_LOW, 1500)).as("pas de répétition tant que le stock reste bas").isNull();
        assertThat(variant(id, SKU).isLowStockAlerted()).isTrue();

        mvc.perform(put("/api/products/" + id + "/restock").with(supplier("sup_1")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"variantSku\":\"%s\",\"quantity\":30}".formatted(SKU))).andExpect(status().isOk());
        assertThat(variant(id, SKU).isLowStockAlerted()).as("drapeau réarmé au-dessus du seuil").isFalse();

        reserve(id, "merch_4", 30);                                        // 8 de nouveau : nouveau franchissement
        Message second = rabbit.receive(Q_M7_STOCK_LOW, 10_000);
        assertThat(second).as("seconde alerte après réarmement").isNotNull();
        assertThat(json.readTree(second.getBody()).get("remainingSharedStock").asInt()).isEqualTo(8);
    }

    @Test
    void unroutablePublicationIsDetectedAndNeverSilentlyLost() {
        MessagingProperties misrouted = new MessagingProperties();
        misrouted.getRoutingKeys().setStockLowAlert("no.queue.bound.to.this.key");
        RabbitStockEventPublisher publisher = new RabbitStockEventPublisher(rabbit, json, misrouted);
        StockLowAlertEvent event = StockLowAlertEvent.of("prd_1", SKU, "sup_1", 3, 10, null);

        assertThatThrownBy(() -> publisher.publishStockLowAlert(event))
                .isInstanceOf(EventPublishException.class).hasMessageContaining("non routable");
    }

    // ------------------------------------------------------------------------------------------ consommation ORDER_CANCELLED

    @Test
    @DisplayName("ORDER_CANCELLED : la déduction de la commande est réintégrée au stock, message ACK, doublons ignorés")
    void orderCancelledReinstatesDeductedStockExactlyOnce() throws Exception {
        String id = createProduct("sup_1", SKU, 50, 0);
        deduct(id, "ord_1", 10);
        assertThat(variant(id, SKU).getPhysicalStock()).isEqualTo(40);

        publish("orders.cancelled", orderCancelled("evt_c1", "ord_1", null));
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(variant(id, SKU).getPhysicalStock()).isEqualTo(50));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(messageCount(Q_ORDER_CANCELLED)).isZero());

        // même eventId rejoué (redélivrance du broker) puis nouvel eventId pour la même commande : aucun effet supplémentaire
        publish("orders.cancelled", orderCancelled("evt_c1", "ord_1", null));
        publish("orders.cancelled", orderCancelled("evt_c2", "ord_1", null));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(mongo.findById("evt:evt_c2", ProcessedOperation.class)).isNotNull());
        assertThat(variant(id, SKU).getPhysicalStock()).as("pas de double réintégration").isEqualTo(50);
        assertThat(mongo.findById("evt:evt_c1", ProcessedOperation.class).getStatus()).isEqualTo(ProcessedOperation.Status.DONE);
        assertThat(mongo.find(new Query(Criteria.where("type").is(MovementType.DEDUCTION_REVERSAL)), StockMovement.class)).hasSize(1);
        assertThat(mongo.find(new Query(Criteria.where("orderId").is("ord_1")), StockDeduction.class))
                .singleElement().satisfies(d -> assertThat(d.getStatus()).isEqualTo(StockDeduction.Status.REVERSED));
        assertStockConsistent(id, SKU);

        // M3 rejoue le deduct d'une commande annulée : refusé, le stock n'est pas re-déduit
        mvc.perform(put("/api/products/" + id + "/deduct").with(service()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"ord_1\",\"variantSku\":\"%s\",\"quantity\":10}".formatted(SKU)))
                .andExpect(status().isConflict());
        assertThat(variant(id, SKU).getPhysicalStock()).isEqualTo(50);
    }

    @Test
    void orderCancelledReleasesTheReferencedReservation() throws Exception {
        String id = createProduct("sup_1", SKU, 100, 0);
        String reservationId = reserve(id, "merch_42", 25);
        assertThat(variant(id, SKU).getAvailableStock()).isEqualTo(75);

        publish("orders.cancelled", orderCancelled("evt_c3", "ord_7", reservationId));

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            assertThat(variant(id, SKU).getAvailableStock()).isEqualTo(100);
            assertThat(mongo.findById(reservationId, StockReservation.class).getStatus()).isEqualTo(ReservationStatus.CANCELLED);
        });
        assertStockConsistent(id, SKU);
    }

    @Test
    @DisplayName("Recovery : M1 arrêté -> les messages restent en file ; au redémarrage du consommateur ils sont traités")
    void messagesPublishedWhileTheConsumerIsDownAreProcessedAfterRestart() throws Exception {
        String id = createProduct("sup_1", SKU, 50, 0);
        deduct(id, "ord_r1", 5);
        listeners.getListenerContainers().forEach(c -> c.stop());
        try {
            publish("orders.cancelled", orderCancelled("evt_r1", "ord_r1", null));
            await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(messageCount(Q_ORDER_CANCELLED)).isEqualTo(1));
            Thread.sleep(1000);
            assertThat(variant(id, SKU).getPhysicalStock()).as("non traité tant que le consommateur est arrêté").isEqualTo(45);
            assertThat(management("/api/queues/%2F/" + Q_ORDER_CANCELLED).get("durable").asBoolean()).isTrue();
        } finally {
            listeners.getListenerContainers().forEach(c -> c.start());
        }
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(variant(id, SKU).getPhysicalStock()).isEqualTo(50));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(messageCount(Q_ORDER_CANCELLED)).isZero());
    }

    // ------------------------------------------------------------------------------------------ messages invalides -> DLQ

    @Test
    @DisplayName("Messages invalides : jamais retentés, déplacés dans la DLQ avec le motif, file principale vidée")
    void invalidMessagesAreDeadLettered() throws Exception {
        String[] invalid = {
                "ceci n'est pas du json",
                "{\"eventId\":\"evt_i1\",\"event\":\"ORDER_CANCELLED\",\"source\":\"M3\"}",                      // orderId manquant
                "{\"eventId\":\"evt_i2\",\"event\":\"AUTRE_EVENEMENT\",\"source\":\"M3\",\"orderId\":\"ord_1\"}"      // mauvais type
        };
        for (String payload : invalid) {
            publish("orders.cancelled", payload);
        }
        for (int i = 0; i < invalid.length; i++) {
            Message dead = rabbit.receive(Q_ORDER_CANCELLED_DLQ, 15_000);
            assertThat(dead).as("message %d en DLQ", i).isNotNull();
            assertThat(dead.getMessageProperties().getHeaders())
                    .containsEntry("x-failure-type", "INVALID_PAYLOAD")
                    .containsEntry("x-original-queue", Q_ORDER_CANCELLED)
                    .containsKey("x-failure-reason");
            assertThat(new String(dead.getBody(), StandardCharsets.UTF_8)).isIn((Object[]) invalid);   // corps conservé pour analyse / rejeu
        }
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(messageCount(Q_ORDER_CANCELLED)).isZero());
        verify(cancellationService, times(0)).handle(any());
        assertThat(mongo.count(new Query(), ProcessedOperation.class)).isZero();
    }

    // ------------------------------------------------------------------------------------------ retry / DLQ

    @Test
    @DisplayName("Retry : deux pannes temporaires puis succès (backoff exponentiel) -> traité, rien en DLQ")
    void transientFailuresAreRetriedUntilSuccess() throws Exception {
        String id = createProduct("sup_1", SKU, 50, 0);
        deduct(id, "ord_t1", 10);
        doThrow(new IllegalStateException("MongoDB indisponible")).doThrow(new IllegalStateException("MongoDB indisponible"))
                .doCallRealMethod().when(cancellationService).handle(any());

        publish("orders.cancelled", orderCancelled("evt_t1", "ord_t1", null));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(variant(id, SKU).getPhysicalStock()).isEqualTo(50));
        verify(cancellationService, times(3)).handle(any(OrderCancelledEvent.class));
        assertThat(rabbit.receive(Q_ORDER_CANCELLED_DLQ, 1000)).isNull();
        assertThat(mongo.findById("evt:evt_t1", ProcessedOperation.class).getStatus()).isEqualTo(ProcessedOperation.Status.DONE);
    }

    @Test
    @DisplayName("DLQ : retries épuisés -> DLQ ; après correction, le rejeu du message est traité (non marqué « traité » par erreur)")
    void exhaustedRetriesGoToTheDeadLetterQueueAndCanBeReplayed() throws Exception {
        String id = createProduct("sup_1", SKU, 50, 0);
        deduct(id, "ord_d1", 10);
        doThrow(new IllegalStateException("panne persistante")).when(cancellationService).handle(any());

        publish("orders.cancelled", orderCancelled("evt_d1", "ord_d1", null));

        Message dead = rabbit.receive(Q_ORDER_CANCELLED_DLQ, 20_000);
        assertThat(dead).as("message en DLQ après épuisement").isNotNull();
        assertThat(dead.getMessageProperties().getHeaders()).containsEntry("x-failure-type", "RETRIES_EXHAUSTED");
        verify(cancellationService, times(3)).handle(any(OrderCancelledEvent.class));    // maxAttempts = 3 en test
        assertThat(variant(id, SKU).getPhysicalStock()).isEqualTo(40);
        assertThat(mongo.findById("evt:evt_d1", ProcessedOperation.class)).as("claim libéré").isNull();

        // la panne est corrigée : on rejoue le message depuis la DLQ
        org.mockito.Mockito.reset(cancellationService);
        publish("orders.cancelled", new String(dead.getBody(), StandardCharsets.UTF_8));
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(variant(id, SKU).getPhysicalStock()).isEqualTo(50));
    }

    @Test
    void permanentErrorsAreNotRetried() throws Exception {
        doThrow(new PermanentProcessingException("référence métier inconnue")).when(cancellationService).handle(any());

        publish("orders.cancelled", orderCancelled("evt_p1", "ord_p1", null));

        Message dead = rabbit.receive(Q_ORDER_CANCELLED_DLQ, 15_000);
        assertThat(dead).isNotNull();
        assertThat(dead.getMessageProperties().getHeaders()).containsEntry("x-failure-type", "PERMANENT_ERROR");
        verify(cancellationService, times(1)).handle(any(OrderCancelledEvent.class));       // une seule tentative
    }
}
