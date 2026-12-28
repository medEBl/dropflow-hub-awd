package com.dropflow.logistics;

import com.dropflow.logistics.config.RabbitMQConfig;
import com.dropflow.logistics.event.ExchangeApprovedEvent;
import com.dropflow.logistics.event.OrderConfirmedEvent;
import com.dropflow.logistics.event.ParcelDeliveredEvent;
import com.dropflow.logistics.event.ShipmentStatusUpdatedEvent;
import com.dropflow.logistics.service.LogisticsEventConsumer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Tests d'intégration sur H2 : RabbitTemplate est simulé (mock), les listeners sont appelés directement
 * avec un Channel simulé pour vérifier l'ACK manuel. Aucun PostgreSQL / RabbitMQ n'est nécessaire.
 */
@SpringBootTest(properties = "dropflow.security.enabled=false") // sécurité : voir LogisticsApiSecurityTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class LogisticsApiIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private LogisticsEventConsumer consumer;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    private final Channel channel = mock(Channel.class);

    private void receiveOrderConfirmed(long orderId, long deliveryTag) throws Exception {
        consumer.onOrderConfirmed(new OrderConfirmedEvent("ORDER_CONFIRMED", orderId, "merch_42", "prd_901",
                "SKU-901-M", "sup_12", new BigDecimal("129.00"), null), channel, deliveryTag);
    }

    private JsonNode json(String url) throws Exception {
        return mapper.readTree(mvc.perform(get(url)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private static final String PACK_BODY = """
            {"logisticsAgentId":"agt_log_03","carrierName":"Aramex Tunisie","packageWeightGrams":450}
            """;

    @Test
    void fullFlowFromOrderConfirmedToParcelDelivered() throws Exception {
        // 1. RabbitMQ -> M4 : ORDER_CONFIRMED crée une collecte TO_COLLECT, puis ACK
        receiveOrderConfirmed(1042, 1L);
        verify(channel).basicAck(1L, false);

        JsonNode pickups = json("/api/logistics/pickups");
        assertThat(pickups).hasSize(1);
        long pickupId = pickups.get(0).get("id").asLong();
        long parcelId = pickups.get(0).get("parcelId").asLong();
        assertThat(pickups.get(0).get("orderId").asLong()).isEqualTo(1042);

        // 2. Agent -> M4 : collecte
        mvc.perform(put("/api/logistics/pickups/" + pickupId + "/collect")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"logisticsAgentId\":\"agt_log_03\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COLLECTED"));

        // 3. Emballage + bordereau -> 201 { trackingNumber: TN-xxxxxx, status: PACKED }
        mvc.perform(post("/api/logistics/parcels/" + parcelId + "/pack")
                        .contentType(MediaType.APPLICATION_JSON).content(PACK_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PACKED"))
                .andExpect(jsonPath("$.trackingNumber").value(org.hamcrest.Matchers.matchesPattern("TN-\\d{6}")));

        mvc.perform(get("/api/logistics/parcels/" + parcelId + "/label"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Aramex Tunisie")));

        // 4. Remise au transporteur
        mvc.perform(put("/api/logistics/parcels/" + parcelId + "/ship"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_TRANSIT"));

        // 5. Livraison -> PARCEL_DELIVERED publié vers M5
        mvc.perform(put("/api/logistics/parcels/" + parcelId + "/deliver"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.codCollected").value(129.00));

        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.EVENTS_EXCHANGE),
                eq(RabbitMQConfig.RK_SHIPMENT_DELIVERED), event.capture());
        ParcelDeliveredEvent delivered = (ParcelDeliveredEvent) event.getValue();
        assertThat(delivered.event()).isEqualTo("PARCEL_DELIVERED");
        assertThat(delivered.orderId()).isEqualTo(1042L);
        assertThat(delivered.codCollected()).isEqualByComparingTo("129.00");

        // Une notification SHIPMENT_STATUS_UPDATED par étape (création, collecte, emballage, expédition, livraison)
        verify(rabbitTemplate, times(5)).convertAndSend(eq(RabbitMQConfig.EVENTS_EXCHANGE),
                eq(RabbitMQConfig.RK_SHIPMENT_STATUS_UPDATED), any(ShipmentStatusUpdatedEvent.class));
    }

    @Test
    void sameOrderConfirmedTwiceCreatesOnlyOneParcel() throws Exception {
        receiveOrderConfirmed(1042, 1L);
        receiveOrderConfirmed(1042, 2L); // message rejoué par RabbitMQ

        verify(channel).basicAck(1L, false);
        verify(channel).basicAck(2L, false);
        assertThat(json("/api/logistics/parcels")).hasSize(1);
    }

    @Test
    void invalidEventGoesToDeadLetterQueue() throws Exception {
        consumer.onOrderConfirmed(new OrderConfirmedEvent("ORDER_CONFIRMED", null, null, null, null, null, null, null),
                channel, 9L);
        // NACK sans requeue : RabbitMQ le déplace dans m4.orders.confirmed.dlq (arguments x-dead-letter-* de la file)
        verify(channel).basicNack(9L, false, false);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
    }

    @Test
    void cannotSkipPhysicalSteps() throws Exception {
        receiveOrderConfirmed(1, 1L);
        long parcelId = json("/api/logistics/parcels").get(0).get("id").asLong();

        // Pas encore collecté -> emballage refusé
        mvc.perform(post("/api/logistics/parcels/" + parcelId + "/pack")
                        .contentType(MediaType.APPLICATION_JSON).content(PACK_BODY))
                .andExpect(status().isConflict());
        // Pas emballé -> expédition refusée (409 du contrat)
        mvc.perform(put("/api/logistics/parcels/" + parcelId + "/ship"))
                .andExpect(status().isConflict());
        // Pas en transit -> livraison refusée
        mvc.perform(put("/api/logistics/parcels/" + parcelId + "/deliver"))
                .andExpect(status().isConflict());
    }

    @Test
    void errorCodesOfTheContract() throws Exception {
        mvc.perform(put("/api/logistics/pickups/999/collect")).andExpect(status().isNotFound());
        mvc.perform(put("/api/logistics/parcels/999/deliver")).andExpect(status().isNotFound());

        receiveOrderConfirmed(5, 1L);
        long parcelId = json("/api/logistics/parcels").get(0).get("id").asLong();
        mvc.perform(post("/api/logistics/parcels/" + parcelId + "/pack")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"carrierName\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.packageWeightGrams").exists());
    }

    @Test
    void unavailableProductPutsParcelInAnomaly() throws Exception {
        receiveOrderConfirmed(77, 1L);
        long pickupId = json("/api/logistics/pickups").get(0).get("id").asLong();

        mvc.perform(put("/api/logistics/pickups/" + pickupId + "/collect")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productAvailable\":false,\"notes\":\"Rupture chez le fournisseur\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"));

        assertThat(json("/api/logistics/parcels?status=ANOMALY")).hasSize(1);
    }

    @Test
    void failedDeliveryIsPublishedOnShipmentFailed() throws Exception {
        receiveOrderConfirmed(8, 1L);
        long pickupId = json("/api/logistics/pickups").get(0).get("id").asLong();
        long parcelId = json("/api/logistics/parcels").get(0).get("id").asLong();
        mvc.perform(put("/api/logistics/pickups/" + pickupId + "/collect")).andExpect(status().isOk());
        mvc.perform(post("/api/logistics/parcels/" + parcelId + "/pack")
                .contentType(MediaType.APPLICATION_JSON).content(PACK_BODY)).andExpect(status().isCreated());
        mvc.perform(put("/api/logistics/parcels/" + parcelId + "/ship")).andExpect(status().isOk());

        mvc.perform(put("/api/logistics/parcels/" + parcelId + "/fail")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Client absent\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"));

        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.EVENTS_EXCHANGE),
                eq(RabbitMQConfig.RK_SHIPMENT_FAILED), any(ShipmentStatusUpdatedEvent.class));
    }

    @Test
    void exchangeApprovedCreatesReplacementParcelWithoutCod() throws Exception {
        consumer.onExchangeApproved(exchangeApproved("1042", "TSHIRT-L", 2), channel, 3L);
        verify(channel).basicAck(3L, false);

        JsonNode parcel = json("/api/logistics/parcels").get(0);
        assertThat(parcel.get("type").asText()).isEqualTo("EXCHANGE_REPLACEMENT");
        assertThat(parcel.get("exchangeId").asLong()).isEqualTo(19L);
        assertThat(parcel.get("orderId").asLong()).isEqualTo(1042L);
        assertThat(parcel.get("productId").asText()).isEqualTo("prd_tshirt_l");
        assertThat(parcel.get("sku").asText()).isEqualTo("TSHIRT-L");
        assertThat(parcel.get("quantity").asInt()).isEqualTo(2);
        assertThat(parcel.get("codAmount").decimalValue()).isEqualByComparingTo("0");
    }

    @Test
    void orderConfirmedIsReadFromM3RealPayload() throws Exception {
        // Message réel de M3 (m3.md, section 7) : orderId en texte, pas de supplierId
        String body = """
                {"eventId":"evt_3d77fc5726fc4ab1a7d868e4ab99c96f","event":"ORDER_CONFIRMED","source":"M3","orderId":"99",
                 "merchantId":"mrc_007","productId":"prd_584460c6ec1d","variantSku":"M3TEST-HOOD-BLK-M-3938",
                 "codAmount":59.00,"timestamp":"2026-12-19T17:51:46.118017653Z"}""";
        consumer.onOrderConfirmed(mapper.readValue(body, OrderConfirmedEvent.class), channel, 6L);
        verify(channel).basicAck(6L, false);

        JsonNode parcel = json("/api/logistics/parcels").get(0);
        assertThat(parcel.get("orderId").asLong()).isEqualTo(99L);
        assertThat(parcel.get("sku").asText()).isEqualTo("M3TEST-HOOD-BLK-M-3938");
        assertThat(parcel.get("codAmount").decimalValue()).isEqualByComparingTo("59.00");
    }

    @Test
    void orderWithSeveralItemsKeepsEveryProductAndQuantity() throws Exception {
        String body = """
                {"event":"ORDER_CONFIRMED","source":"M3","orderId":"100","merchantId":"mrc_007","productId":"prd_1",
                 "variantSku":"TSHIRT-L","codAmount":120.00,"items":[
                   {"productId":"prd_1","variantSku":"TSHIRT-L","quantity":2},
                   {"productId":"prd_2","variantSku":"MUG-BLK","quantity":3}]}""";
        consumer.onOrderConfirmed(mapper.readValue(body, OrderConfirmedEvent.class), channel, 7L);
        verify(channel).basicAck(7L, false);

        JsonNode parcels = json("/api/logistics/parcels");
        assertThat(parcels).hasSize(1); // le fetch join des articles ne doit pas dupliquer le colis
        JsonNode items = parcels.get(0).get("items");
        assertThat(items).hasSize(2);
        assertThat(items.get(0).get("sku").asText()).isEqualTo("TSHIRT-L");
        assertThat(items.get(0).get("quantity").asInt()).isEqualTo(2);
        assertThat(items.get(1).get("sku").asText()).isEqualTo("MUG-BLK");
        assertThat(items.get(1).get("quantity").asInt()).isEqualTo(3);
        assertThat(json("/api/logistics/pickups").get(0).get("items")).hasSize(2);
    }

    @Test
    void orderWithoutItemsKeepsTheFirstProduct() throws Exception {
        receiveOrderConfirmed(101L, 8L);
        JsonNode items = json("/api/logistics/parcels").get(0).get("items");
        assertThat(items).hasSize(1);
        assertThat(items.get(0).get("productId").asText()).isEqualTo("prd_901");
        assertThat(items.get(0).get("quantity").isNull()).isTrue();
    }

    @Test
    void orderItemWithoutQuantityGoesToDeadLetterQueue() throws Exception {
        consumer.onOrderConfirmed(new OrderConfirmedEvent("ORDER_CONFIRMED", 102L, "mrc_007", "prd_1", "TSHIRT-L", null,
                BigDecimal.TEN, List.of(new OrderConfirmedEvent.Item("prd_1", "TSHIRT-L", null))), channel, 9L);
        verify(channel).basicNack(9L, false, false);
        assertThat(json("/api/logistics/parcels")).isEmpty();
    }

    @Test
    void exchangeApprovedIsReadFromM6RealPayload() throws Exception {
        // Message réel de M6 (m6.md, section 7), avec un orderId M3 numérique en texte
        String body = """
                {"eventType":"EXCHANGE_APPROVED","eventId":"b74f7bf9-7de2-4eac-bc38-d78c60abdf67",
                 "occurredAt":"2026-12-10T22:24:21.591389Z","exchangeId":9,"orderId":"12","merchantId":"mrc_007",
                 "productId":"prd_tshirt_m","returnedSku":"TSHIRT-M","replacementProductId":"prd_tshirt_l",
                 "replacementSku":"TSHIRT-L","quantity":1,"restock":true,"itemCondition":"INTACT_SEALED"}""";
        ExchangeApprovedEvent event = mapper.readValue(body, ExchangeApprovedEvent.class);

        assertThat(event.orderId()).isEqualTo("12");
        assertThat(event.replacementSku()).isEqualTo("TSHIRT-L");
        assertThat(event.quantity()).isEqualTo(1);
    }

    @Test
    void exchangeApprovedWithoutReplacementSkuOrWithTextOrderIdGoesToDeadLetterQueue() throws Exception {
        consumer.onExchangeApproved(exchangeApproved("1042", null, 1), channel, 4L);
        consumer.onExchangeApproved(exchangeApproved("ord_1001", "TSHIRT-L", 1), channel, 5L);

        verify(channel).basicNack(4L, false, false);
        verify(channel).basicNack(5L, false, false);
        assertThat(json("/api/logistics/parcels")).isEmpty();
    }

    private static ExchangeApprovedEvent exchangeApproved(String orderId, String replacementSku, Integer quantity) {
        return new ExchangeApprovedEvent("EXCHANGE_APPROVED", "evt-19", 19L, orderId, "mrc_007",
                "prd_tshirt_l", replacementSku, quantity);
    }
}
