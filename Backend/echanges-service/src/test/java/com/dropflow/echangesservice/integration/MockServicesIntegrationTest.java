package com.dropflow.echangesservice.integration;

import com.dropflow.echangesservice.repository.ExchangeRequestRepository;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Real Feign HTTP calls + Resilience4j, against the "mock" profile stubs of M3 and M1
 * served by the same app on port 18186 (see mock.MockCommandesController / MockProduitsController).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = "server.port=18186")
@AutoConfigureMockMvc
@ActiveProfiles("mock")
class MockServicesIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ExchangeRequestRepository repository;

    @Autowired
    private CircuitBreakerRegistry circuitBreakers;

    @Autowired
    private OrderVerifier orderVerifier;

    @BeforeEach
    void clean() {
        repository.deleteAll();
    }

    @AfterEach
    void closeCircuits() {
        circuitBreakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
    }

    private ResultActions create(String orderId, String productId, String replacementId) throws Exception {
        return mvc.perform(post("/api/exchanges").contentType(MediaType.APPLICATION_JSON).content("""
                {"orderId":"%s","productId":"%s","merchantId":"mrc_007","requestedBy":"agt_call_07",
                 "reason":"WRONG_SIZE","quantity":1,"replacementProductId":"%s"}""".formatted(orderId, productId, replacementId)));
    }

    private long idOf(ResultActions result) throws Exception {
        String location = result.andReturn().getResponse().getHeader("Location");
        return Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
    }

    private void inspect(long id) throws Exception {
        mvc.perform(post("/api/exchanges/{id}/inspect", id).contentType(MediaType.APPLICATION_JSON).content("""
                        {"inspectorAgentId":"agt_log_03","itemCondition":"INTACT_SEALED","restockEligible":true}"""))
                .andExpect(status().isCreated());
    }

    private ResultActions approve(long id) throws Exception {
        return mvc.perform(put("/api/exchanges/{id}/approve", id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"decidedBy\":\"adm_01\"}"));
    }

    @Test
    void deliveredOrderIsVerifiedAndCanBeApproved() throws Exception {
        long id = idOf(create("ord_1001", "prd_tshirt_m", "prd_tshirt_l")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderVerification").value("VERIFIED"))
                .andExpect(jsonPath("$.returnedSku").value("TSHIRT-M")));
        inspect(id);

        approve(id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        assertThat(repository.findById(id).orElseThrow().getReplacementSku()).isEqualTo("SKU-PRD_TSHIRT_L");
    }

    @Test
    void orderNotDeliveredIsRefused() throws Exception {
        create("ord_shipped_1", "prd_tshirt_m", "prd_tshirt_m")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("https://dropflow-hub.local/problems/order-not-eligible"))
                .andExpect(jsonPath("$.reason").value("NOT_DELIVERED"));
    }

    @Test
    void unknownOrderIsRefusedWithoutTrippingTheBreaker() throws Exception {
        create("ord_missing_1", "prd_tshirt_m", "prd_tshirt_m")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.reason").value("ORDER_NOT_FOUND"));
        assertThat(circuitBreakers.circuitBreaker(OrderVerifier.BREAKER).getMetrics().getNumberOfFailedCalls()).isZero();
    }

    @Test
    void invalidM3IdIsNotFoundAndNotAFailure() throws Exception {
        create("ord_badid_x", "prd_tshirt_m", "prd_tshirt_m")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.reason").value("ORDER_NOT_FOUND"));
        assertThat(circuitBreakers.circuitBreaker(OrderVerifier.BREAKER).getMetrics().getNumberOfFailedCalls()).isZero();
    }

    @Test
    void productNotInOrderIsRefused() throws Exception {
        create("ord_1001", "prd_hat", "prd_hat")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.reason").value("PRODUCT_NOT_IN_ORDER"));
    }

    @Test
    void m3DownFallsBackToUnverifiedThenApproveIs503() throws Exception {
        long id = idOf(create("ord_down_1", "prd_tshirt_m", "prd_tshirt_m")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
                .andExpect(jsonPath("$.orderVerification").value("UNVERIFIED")));
        inspect(id);

        approve(id)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.type").value("https://dropflow-hub.local/problems/dependency-unavailable"))
                .andExpect(jsonPath("$.dependency").value("commandes-service"));
        assertThat(repository.findById(id).orElseThrow().getStatus().name()).isEqualTo("INSPECTED");
    }

    @Test
    void replacementOutOfStockIs409() throws Exception {
        long id = idOf(create("ord_1001", "prd_tshirt_m", "prd_oos_xl").andExpect(status().isCreated()));
        inspect(id);

        approve(id)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://dropflow-hub.local/problems/replacement-unavailable"))
                .andExpect(jsonPath("$.stock").value(0));
    }

    @Test
    void replacementCanBeASku() throws Exception {
        long id = idOf(create("ord_1001", "prd_tshirt_m", "TEE-BLK-L").andExpect(status().isCreated()));
        inspect(id);

        approve(id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void replacementUnknownToM1Is409WithoutTrippingTheBreaker() throws Exception {
        for (String unknown : new String[]{"prd_missing_1", "MISSING-SKU"}) {
            repository.deleteAll();
            long id = idOf(create("ord_1001", "prd_tshirt_m", unknown).andExpect(status().isCreated()));
            inspect(id);

            approve(id)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.type").value("https://dropflow-hub.local/problems/replacement-unavailable"));
        }
        assertThat(circuitBreakers.circuitBreaker(StockChecker.BREAKER).getMetrics().getNumberOfFailedCalls()).isZero();
    }

    @Test
    void m1DownIs503() throws Exception {
        long id = idOf(create("ord_1001", "prd_tshirt_m", "prd_down_1").andExpect(status().isCreated()));
        inspect(id);

        approve(id)
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.dependency").value("produits-service"));
    }

    @Test
    void repeatedFailuresOpenTheCircuit() {
        for (int i = 0; i < 5; i++) {
            assertThat(orderVerifier.check("ord_down_" + i, "prd_tshirt_m", null, 1).check()).isEqualTo(OrderCheck.UNAVAILABLE);
        }
        assertThat(circuitBreakers.circuitBreaker(OrderVerifier.BREAKER).getState())
                .isEqualTo(CircuitBreaker.State.OPEN);

        // While open, even a healthy order is not sent to M3: the fallback answers at once.
        assertThat(orderVerifier.check("ord_1001", "prd_tshirt_m", null, 1).check()).isEqualTo(OrderCheck.UNAVAILABLE);
    }
}
