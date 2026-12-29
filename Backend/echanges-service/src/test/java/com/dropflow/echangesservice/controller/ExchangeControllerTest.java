package com.dropflow.echangesservice.controller;

import com.dropflow.echangesservice.client.dto.ProductAvailability;
import com.dropflow.echangesservice.integration.OrderAnswer;
import com.dropflow.echangesservice.integration.OrderCheck;
import com.dropflow.echangesservice.integration.OrderVerifier;
import com.dropflow.echangesservice.integration.StockChecker;
import com.dropflow.echangesservice.integration.StockMover;
import com.dropflow.echangesservice.repository.ExchangeRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Full HTTP flow on H2: status codes, JSON shapes and RFC 7807 errors. M3/M1 are mocked (always OK). */
@SpringBootTest
@AutoConfigureMockMvc
class ExchangeControllerTest {

    private static final MediaType PROBLEM = MediaType.APPLICATION_PROBLEM_JSON;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ExchangeRequestRepository repository;

    @MockitoBean
    private OrderVerifier orderVerifier;

    @MockitoBean
    private StockChecker stockChecker;

    @MockitoBean
    private StockMover stockMover;

    @BeforeEach
    void clean() {
        repository.deleteAll();
        when(orderVerifier.check(anyString(), anyString(), any(), anyInt()))
                .thenReturn(new OrderAnswer(OrderCheck.VERIFIED, "TEE-M"));
        when(stockMover.deduct(any(), any(), anyInt(), any())).thenReturn(StockMover.Result.DONE);
        when(stockMover.restock(any(), any(), anyInt(), any())).thenReturn(StockMover.Result.DONE);
        when(stockChecker.availability(anyString(), anyInt()))
                .thenAnswer(inv -> Optional.of(new ProductAvailability(inv.getArgument(0), "prd_m1", "TEE-L", true, 50)));
    }

    private long createExchange(String orderId) throws Exception {
        MvcResult result = mvc.perform(post("/api/exchanges").contentType(MediaType.APPLICATION_JSON).content("""
                        {"orderId":"%s","productId":"prd_1","merchantId":"mrc_007",
                         "requestedBy":"agt_call_07","reason":"WRONG_SIZE","quantity":1}""".formatted(orderId)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/exchanges/")))
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
                .andExpect(jsonPath("$.orderVerification").value("VERIFIED"))
                .andExpect(jsonPath("$.replacementProductId").value("prd_1"))
                .andReturn();
        String location = result.getResponse().getHeader("Location");
        return Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
    }

    @Test
    void happyPathCreateInspectApprove() throws Exception {
        long id = createExchange("ord_1");

        mvc.perform(post("/api/exchanges/{id}/inspect", id).contentType(MediaType.APPLICATION_JSON).content("""
                        {"inspectorAgentId":"agt_log_03","itemCondition":"INTACT_SEALED","restockEligible":true}"""))
                .andExpect(status().isCreated())
                .andExpect(content().json("""
                        {"exchangeId":%d,"status":"INSPECTED"}""".formatted(id), true));

        mvc.perform(put("/api/exchanges/{id}/approve", id).contentType(MediaType.APPLICATION_JSON).content("""
                        {"decidedBy":"adm_01"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        mvc.perform(get("/api/exchanges/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedBy").value("adm_01"))
                .andExpect(jsonPath("$.inspection.itemCondition").value("INTACT_SEALED"))
                .andExpect(jsonPath("$.inspection.restockEligible").value(true));
    }

    @Test
    void listFiltersByStatusAndMerchant() throws Exception {
        long id = createExchange("ord_2");
        createExchange("ord_3");
        mvc.perform(put("/api/exchanges/{id}/reject", id).contentType(MediaType.APPLICATION_JSON).content("""
                {"decidedBy":"adm_01","reason":"Out of exchange window"}""")).andExpect(status().isOk());

        mvc.perform(get("/api/exchanges")).andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(get("/api/exchanges").param("status", "REJECTED"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].orderId").value("ord_2"));
        mvc.perform(get("/api/exchanges").param("merchantId", "nobody")).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void validationErrorIsProblemDetail400() throws Exception {
        mvc.perform(post("/api/exchanges").contentType(MediaType.APPLICATION_JSON).content("""
                        {"orderId":"","productId":"prd_1","merchantId":"mrc_007","requestedBy":"agt",
                         "reason":"WRONG_SIZE","quantity":0}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM))
                .andExpect(jsonPath("$.title").value("Validation failed"))
                .andExpect(jsonPath("$.errors.orderId").exists())
                .andExpect(jsonPath("$.errors.quantity").exists())
                .andExpect(jsonPath("$.instance").value("/api/exchanges"))
                .andExpect(jsonPath("$.trace").doesNotExist());
    }

    @Test
    void inconsistentRestockIs400() throws Exception {
        long id = createExchange("ord_4");
        mvc.perform(post("/api/exchanges/{id}/inspect", id).contentType(MediaType.APPLICATION_JSON).content("""
                        {"inspectorAgentId":"agt_log_03","itemCondition":"DAMAGED_BY_CUSTOMER","restockEligible":true}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.restockConsistent").exists());
    }

    @Test
    void unknownEnumInBodyIs400() throws Exception {
        mvc.perform(post("/api/exchanges").contentType(MediaType.APPLICATION_JSON).content("""
                        {"orderId":"o","productId":"p","merchantId":"m","requestedBy":"a","reason":"BORED","quantity":1}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM))
                .andExpect(jsonPath("$.title").value("Malformed request body"));
    }

    @Test
    void unknownStatusFilterIs400() throws Exception {
        mvc.perform(get("/api/exchanges").param("status", "FOO"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid parameter"));
    }

    @Test
    void unknownIdIs404ProblemDetail() throws Exception {
        mvc.perform(get("/api/exchanges/{id}", 999_999))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM))
                .andExpect(jsonPath("$.type").value("https://dropflow-hub.local/problems/exchange-not-found"))
                .andExpect(jsonPath("$.exchangeId").value(999_999));
    }

    @Test
    void approvingBeforeInspectionIs409() throws Exception {
        long id = createExchange("ord_5");
        mvc.perform(put("/api/exchanges/{id}/approve", id).contentType(MediaType.APPLICATION_JSON).content("""
                        {"decidedBy":"adm_01"}"""))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM))
                .andExpect(jsonPath("$.currentStatus").value("PENDING_VERIFICATION"))
                .andExpect(jsonPath("$.targetStatus").value("APPROVED"));
    }

    @Test
    void secondInspectionIs409() throws Exception {
        long id = createExchange("ord_6");
        String body = """
                {"inspectorAgentId":"agt_log_03","itemCondition":"INTACT_OPENED","restockEligible":false}""";
        mvc.perform(post("/api/exchanges/{id}/inspect", id).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/exchanges/{id}/inspect", id).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
    }

    @Test
    void duplicateOpenRequestIs409() throws Exception {
        createExchange("ord_7");
        mvc.perform(post("/api/exchanges").contentType(MediaType.APPLICATION_JSON).content("""
                        {"orderId":"ord_7","productId":"prd_1","merchantId":"mrc_007",
                         "requestedBy":"agt_call_07","reason":"WRONG_SIZE","quantity":1}"""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Duplicate exchange request"));
    }

    @Test
    void swaggerDocsAreServed() throws Exception {
        mvc.perform(get("/api/exchanges/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/exchanges/{id}/inspect']").exists())
                .andExpect(jsonPath("$.paths['/api/exchanges/{id}/cancel']").exists())
                .andExpect(content().string(not(containsString("restockConsistent"))));
    }
}
