package com.dropwear.m1.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import com.dropwear.m1.support.AbstractIntegrationTest;

/**
 * Contrats de M1 avec ses pairs de la présentation (pages 21-24), rejoués de bout en bout contre M1 réel
 * (MongoDB + RabbitMQ réels).
 *
 * <p><b>Périmètre honnête :</b> les microservices M2, M3, M5, M6 et M7 ne sont PAS démarrés ici. Chaque pair est
 * simulé par un client HTTP / AMQP qui joue son rôle (jeton SERVICE, même chemin REST, même file) : on prouve donc
 * que M1 respecte le contrat attendu par chacun, pas que leur code client actuel l'appelle correctement.
 */
class PeerServiceContractsIT extends AbstractIntegrationTest {

    private static final String SKU = "WATCH-BLK-PRO";

    @Autowired RabbitTemplate rabbit;

    @Test
    @DisplayName("Scénario complet : fournisseur -> M2 -> marchand -> M3 -> M5 -> M7 -> annulation M3 -> retour M6")
    void dropflowScenarioAcrossTheServices() throws Exception {
        // ----- Fournisseur : POST /api/products (Front -> API Gateway -> M1)
        String productId = createProduct("sup_1", SKU, 60, 10);

        // ----- M2 (intégration boutiques) : GET /api/products/sku/{code} -> 200 (productId vérifié)
        mvc.perform(get("/api/products/sku/" + SKU).with(as("m2-store-integration", "SERVICE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(productId))
                .andExpect(jsonPath("$.productStatus").value("ACTIVE"));

        // ----- Marchand : POST /api/products/{id}/reserve -> 201 {reservationId, status:"ACTIVE"} (page 24)
        MvcResult reserved = mvc.perform(post("/api/products/" + productId + "/reserve").with(merchant("merch_42"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"merchantId\":\"merch_42\",\"variantSku\":\"%s\",\"reservedQty\":50,\"durationHours\":48}".formatted(SKU)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE")).andReturn();
        String reservationId = body(reserved).get("reservationId").asText();

        // ----- M7 (journalisation) : STOCK_LOW_ALERT reçu sur sa file (10 disponibles <= seuil 10)
        Message alertMessage = rabbit.receive(Q_M7_STOCK_LOW, 10_000);
        assertThat(alertMessage).as("M7 reçoit STOCK_LOW_ALERT").isNotNull();
        JsonNode alert = json.readTree(alertMessage.getBody());
        assertThat(alert.get("event").asText()).isEqualTo("STOCK_LOW_ALERT");
        assertThat(alert.get("source").asText()).isEqualTo("M1");
        assertThat(alert.get("productId").asText()).isEqualTo(productId);
        assertThat(alert.get("remainingSharedStock").asInt()).isEqualTo(10);
        assertThat(alert.has("eventId") && alert.has("timestamp")).isTrue();

        // ----- M5 (finance) : GET /api/products/{id} -> prix de gros exact, avec un jeton de service
        mvc.perform(get("/api/products/" + productId).with(as("m5-transactions", "SERVICE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variants[0].wholesalePrice").value(129.9))
                .andExpect(jsonPath("$.currency").value("TND"));

        // ----- M3 (call center) : PUT /api/products/{id}/deduct après confirmation -> 200 ; rejeu -> idempotent
        String deduct = "{\"orderId\":\"ord_501\",\"merchantId\":\"merch_42\",\"variantSku\":\"%s\",\"quantity\":4,\"reservationId\":\"%s\"}"
                .formatted(SKU, reservationId);
        mvc.perform(put("/api/products/" + productId + "/deduct").with(as("m3-orders", "SERVICE"))
                        .contentType(MediaType.APPLICATION_JSON).content(deduct))
                .andExpect(status().isOk()).andExpect(jsonPath("$.physicalStock").value(56))
                .andExpect(jsonPath("$.duplicate").value(false));
        mvc.perform(put("/api/products/" + productId + "/deduct").with(as("m3-orders", "SERVICE"))
                        .contentType(MediaType.APPLICATION_JSON).content(deduct))
                .andExpect(status().isOk()).andExpect(jsonPath("$.duplicate").value(true));

        // ----- M3 : stock insuffisant -> 409 (page 23)
        mvc.perform(put("/api/products/" + productId + "/deduct").with(as("m3-orders", "SERVICE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"ord_502\",\"variantSku\":\"%s\",\"quantity\":9999}".formatted(SKU)))
                .andExpect(status().isConflict());

        // ----- M3 annule la commande : ORDER_CANCELLED sur l'échange -> M1 réintègre le stock
        MessageProperties props = new MessageProperties();
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        String cancelled = """
                {"eventId":"evt_m3_1","event":"ORDER_CANCELLED","source":"M3","orderId":"ord_501",
                 "reservationId":"%s","timestamp":"2026-11-12T09:15:00Z"}""".formatted(reservationId);
        rabbit.send(EXCHANGE, "orders.cancelled", new Message(cancelled.getBytes(StandardCharsets.UTF_8), props));
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            assertThat(variant(productId, SKU).getPhysicalStock()).isEqualTo(60);          // 4 réintégrés
            assertThat(variant(productId, SKU).getAvailableStock()).isEqualTo(60);          // + 46 non consommés libérés
            assertThat(variant(productId, SKU).getReservedStock()).isZero();
        });
        assertStockConsistent(productId, SKU);

        // ----- M6 (échanges SAV) : retour d'un article -> réapprovisionnement idempotent par référence de retour
        String restock = "{\"variantSku\":\"%s\",\"quantity\":2,\"referenceId\":\"exchange-9\"}".formatted(SKU);
        mvc.perform(put("/api/products/" + productId + "/restock").with(as("m6-exchanges", "SERVICE"))
                        .contentType(MediaType.APPLICATION_JSON).content(restock))
                .andExpect(status().isOk()).andExpect(jsonPath("$.physicalStock").value(62));
        mvc.perform(put("/api/products/" + productId + "/restock").with(as("m6-exchanges", "SERVICE"))
                        .contentType(MediaType.APPLICATION_JSON).content(restock))
                .andExpect(status().isOk()).andExpect(jsonPath("$.physicalStock").value(62)).andExpect(jsonPath("$.duplicate").value(true));
        assertStockConsistent(productId, SKU);
    }

    @Test
    void peersWithoutTheServiceRoleCannotCallInternalEndpoints() throws Exception {
        String productId = createProduct("sup_1", SKU, 10, 1);
        mvc.perform(put("/api/products/" + productId + "/deduct").with(as("someone", "CLIENT"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"o\",\"variantSku\":\"%s\",\"quantity\":1}".formatted(SKU)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/products/sku/" + SKU)).andExpect(status().isUnauthorized());
    }
}
