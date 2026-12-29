package com.dropflow.logistics.client;

import com.dropflow.logistics.event.OrderConfirmedEvent;
import com.dropflow.logistics.repository.ShipmentRepository;
import com.dropflow.logistics.service.LogisticsService;
import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * L'appel OpenFeign vers M3, avec un faux M3 (serveur HTTP local) : réponse normale, commande inconnue, panne,
 * circuit ouvert. Le vrai application.properties est chargé, pour tester aussi les réglages Feign et Resilience4j.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "file:src/main/resources/application.properties", properties = {
        "spring.datasource.url=jdbc:h2:mem:logistics_recipient;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
        "spring.jpa.hibernate.ddl-auto=create-drop", "dropflow.security.enabled=true", "eureka.client.enabled=false",
        "spring.cloud.config.enabled=false",
        "spring.rabbitmq.listener.simple.auto-startup=false"})
class RecipientFromOrderServiceTest {

    private static final HttpServer M3 = startFakeM3();
    private static final AtomicInteger calls = new AtomicInteger();
    private static volatile int status;
    private static volatile String authorization;

    @Autowired private MockMvc mvc;
    @Autowired private LogisticsService service;
    @Autowired private ShipmentRepository shipments;
    @Autowired private CircuitBreakerRegistry circuitBreakers;
    @MockitoBean private JwtDecoder jwtDecoder;
    @MockitoBean private RabbitTemplate rabbitTemplate;

    private long parcelId;

    private static HttpServer startFakeM3() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/orders/1042", exchange -> {
                calls.incrementAndGet();
                authorization = exchange.getRequestHeaders().getFirst("Authorization");
                byte[] body = """
                        {"id":1042,"status":"CONFIRMED","customer":{"id":5,"fullName":"Amira Ben Ali","phone":"+21620111222",
                         "address":"12 rue de Marseille","city":"Tunis"},"items":[]}""".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void addressOfFakeM3(DynamicPropertyRegistry registry) {
        registry.add("dropflow.clients.commandes-service.url", () -> "http://127.0.0.1:" + M3.getAddress().getPort());
    }

    @AfterAll
    static void stopFakeM3() {
        M3.stop(0);
    }

    @BeforeEach
    void setUp() throws Exception {
        when(jwtDecoder.decode(anyString())).thenAnswer(call -> Jwt.withTokenValue(call.getArgument(0)).header("alg", "none")
                .subject("sub").claim("preferred_username", "logistic1")
                .claim("realm_access", Map.of("roles", List.of("LOGISTICS"))).build());
        circuitBreakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
        shipments.deleteAll();
        service.createShipmentForOrder(new OrderConfirmedEvent("ORDER_CONFIRMED", 1042L, "mrc_007", "prd_1", "SKU-1", null,
                new BigDecimal("50.00"), null));
        parcelId = shipments.findAll().get(0).getId();
        status = 200;
        calls.set(0);
    }

    private ResultActions read(String what) throws Exception {
        return mvc.perform(get("/api/logistics/parcels/" + parcelId + what).header("Authorization", "Bearer my-token"));
    }

    private void pack() throws Exception {
        long pickupId = service.listPickups(com.dropflow.logistics.enums.PickupStatus.TO_COLLECT).get(0).id();
        mvc.perform(put("/api/logistics/pickups/" + pickupId + "/collect").header("Authorization", "Bearer my-token"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/logistics/parcels/" + parcelId + "/pack").header("Authorization", "Bearer my-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"logisticsAgentId\":\"x\",\"carrierName\":\"Aramex\",\"packageWeightGrams\":450}"))
                .andExpect(status().isCreated());
    }

    @Test
    void recipientIsReadFromM3WithTheCallersToken() throws Exception {
        read("/recipient").andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(1042))
                .andExpect(jsonPath("$.fullName").value("Amira Ben Ali"))
                .andExpect(jsonPath("$.address").value("12 rue de Marseille"));
        assertThat(authorization).isEqualTo("Bearer my-token");
    }

    @Test
    void labelCarriesTheAddress() throws Exception {
        pack();
        read("/label").andExpect(status().isOk())
                .andExpect(content().string(containsString("Destinataire  : Amira Ben Ali, +21620111222, 12 rue de Marseille, Tunis")));
    }

    @Test
    void m3Down_recipientAnswers503AndLabelIsStillPrinted() throws Exception {
        pack();
        status = 500;
        read("/recipient").andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Service unavailable"));
        read("/label").andExpect(status().isOk())
                .andExpect(content().string(containsString("adresse indisponible, voir la commande 1042")));
    }

    @Test
    void afterFiveFailuresTheCircuitOpensAndM3IsNoLongerCalled() throws Exception {
        status = 500;
        for (int i = 0; i < 8; i++) {
            read("/recipient").andExpect(status().isServiceUnavailable());
        }
        assertThat(calls.get()).isEqualTo(5);
    }

    @Test
    void unknownOrderIs404AndNeverOpensTheCircuit() throws Exception {
        status = 404;
        for (int i = 0; i < 8; i++) {
            read("/recipient").andExpect(status().isNotFound());
        }
        assertThat(calls.get()).isEqualTo(8);
    }

    @Test
    void parcelHeavierThanTheConfiguredLimitIsRefused() throws Exception {
        mvc.perform(post("/api/logistics/parcels/" + parcelId + "/pack").header("Authorization", "Bearer my-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"logisticsAgentId\":\"x\",\"carrierName\":\"Aramex\",\"packageWeightGrams\":30001}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.packageWeightGrams").value("packageWeightGrams must be at most 30000"));
    }

    /** La Gateway n'envoie vers M4 que /api/logistics/** : la documentation doit y rester, ouverte et complète. */
    @Test
    void documentationIsServedUnderTheGatewayPath() throws Exception {
        String pack = "$.paths['/api/logistics/parcels/{id}/pack'].post.responses";
        mvc.perform(get("/api/logistics/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/api/logistics/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.servers[0].url").value("/"))
                .andExpect(jsonPath("$.components.securitySchemes.bearer.scheme").value("bearer"))
                .andExpect(jsonPath(pack + "['201'].content").isNotEmpty())
                .andExpect(jsonPath("$.paths['/api/logistics/parcels'].get.responses['200'].content").isNotEmpty())
                .andExpect(jsonPath(pack + "['401']").exists())
                .andExpect(jsonPath(pack + "['403']").exists())
                .andExpect(jsonPath(pack + "['409'].content['application/problem+json'].schema['$ref']")
                        .value("#/components/schemas/ProblemDetail"))
                .andExpect(jsonPath("$.components.schemas.ProblemDetail.properties.detail").exists());
    }

    @Test
    void springErrorsAreProblemDetailsToo() throws Exception {
        mvc.perform(delete("/api/logistics/parcels/" + parcelId).header("Authorization", "Bearer my-token"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }
}
