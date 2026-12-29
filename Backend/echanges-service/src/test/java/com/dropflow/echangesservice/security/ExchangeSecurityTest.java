package com.dropflow.echangesservice.security;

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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S8 with security ON: who may call what, actors taken from the token, merchants limited to their own data. */
@SpringBootTest(properties = {"dropflow.security.enabled=true",
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://localhost:8180/realms/dropflow/protocol/openid-connect/certs"})
@AutoConfigureMockMvc
class ExchangeSecurityTest {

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

    /** A Keycloak-like token: preferred_username + realm_access.roles (+ merchant_id for merchants). */
    private static RequestPostProcessor user(String username, String role, String merchantId) {
        Map<String, Object> realmAccess = Map.of("roles", List.of(role, "offline_access"));
        return jwt().jwt(token -> {
            token.subject("sub-" + username).claim("preferred_username", username).claim("realm_access", realmAccess);
            if (merchantId != null) {
                token.claim("merchant_id", merchantId);
            }
        }).authorities(Roles.fromRealmAccess(realmAccess));
    }

    private static RequestPostProcessor user(String username, String role) {
        return user(username, role, null);
    }

    private static final String CREATE = """
            {"orderId":"%s","productId":"prd_1","merchantId":"mrc_999","requestedBy":"someone_else",
             "reason":"WRONG_SIZE","quantity":1}""";
    private static final String INSPECT = """
            {"inspectorAgentId":"fake","itemCondition":"INTACT_SEALED","restockEligible":true}""";

    private long create(RequestPostProcessor who, String orderId) throws Exception {
        String location = mvc.perform(post("/api/exchanges").with(who).contentType(MediaType.APPLICATION_JSON)
                        .content(CREATE.formatted(orderId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        return Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
    }

    @Test
    void noTokenIs401InProblemDetailsFormat() throws Exception {
        mvc.perform(get("/api/exchanges"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer realm=\"dropflow\""))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("https://dropflow-hub.local/problems/unauthorized"))
                .andExpect(jsonPath("$.instance").value("/api/exchanges"));
    }

    @Test
    void docsHealthAndMockStubsStayPublic() throws Exception {
        mvc.perform(get("/api/exchanges/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.keycloak.flows.password.tokenUrl")
                        .value("http://localhost:8180/realms/dropflow/protocol/openid-connect/token"));
        // Public = no token asked; health itself may be DOWN in tests (no RabbitMQ), that is not the point here
        mvc.perform(get("/actuator/health"))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotIn(401, 403));
    }

    @Test
    void wrongRoleIs403() throws Exception {
        mvc.perform(post("/api/exchanges").with(user("logistic1", "LOGISTICS")).contentType(MediaType.APPLICATION_JSON)
                        .content(CREATE.formatted("ord_1")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("https://dropflow-hub.local/problems/forbidden"));
        mvc.perform(get("/api/exchanges").with(user("x", "SUPPLIER"))).andExpect(status().isForbidden());
    }

    @Test
    void eachStepByItsRoleAndActorsComeFromTheToken() throws Exception {
        long id = create(user("agent1", "AGENT"), "ord_1");
        mvc.perform(get("/api/exchanges/{id}", id).with(user("agent1", "AGENT")))
                .andExpect(jsonPath("$.requestedBy").value("agent1"));

        mvc.perform(post("/api/exchanges/{id}/inspect", id).with(user("agent1", "AGENT"))
                .contentType(MediaType.APPLICATION_JSON).content(INSPECT)).andExpect(status().isForbidden());
        mvc.perform(post("/api/exchanges/{id}/inspect", id).with(user("logistic1", "LOGISTICS"))
                .contentType(MediaType.APPLICATION_JSON).content(INSPECT)).andExpect(status().isCreated());
        mvc.perform(get("/api/exchanges/{id}", id).with(user("logistic1", "LOGISTICS")))
                .andExpect(jsonPath("$.inspection.inspectorAgentId").value("logistic1"));

        mvc.perform(put("/api/exchanges/{id}/approve", id).with(user("logistic1", "LOGISTICS"))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(put("/api/exchanges/{id}/approve", id).with(user("admin1", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decidedBy\":\"not_me\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/exchanges/{id}", id).with(user("admin1", "ADMIN")))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedBy").value("admin1"));
    }

    @Test
    void aRequestIsEditedAndDeletedOnlyByItsPeopleAndOnlyBeforeTheInspection() throws Exception {
        String edit = """
                {"reason":"DEFECTIVE","description":"The zip is broken","quantity":2,"replacementProductId":""}""";
        RequestPostProcessor owner = user("merchant1", "MERCHANT", "mrc_007");
        RequestPostProcessor other = user("merchant2", "MERCHANT", "mrc_008");
        RequestPostProcessor logistics = user("logistic1", "LOGISTICS");
        long id = create(owner, "ord_edit");
        long inspected = create(owner, "ord_inspected");
        mvc.perform(post("/api/exchanges/{id}/inspect", inspected).with(logistics)
                .contentType(MediaType.APPLICATION_JSON).content(INSPECT)).andExpect(status().isCreated());

        mvc.perform(put("/api/exchanges/{id}", id).with(owner).contentType(MediaType.APPLICATION_JSON).content(edit))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reason").value("DEFECTIVE"))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.replacementProductId").value("prd_1"));
        mvc.perform(put("/api/exchanges/{id}", id).with(owner).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        for (var refused : Map.of(other, 404, logistics, 403).entrySet()) {
            mvc.perform(put("/api/exchanges/{id}", id).with(refused.getKey())
                    .contentType(MediaType.APPLICATION_JSON).content(edit)).andExpect(status().is(refused.getValue()));
            mvc.perform(delete("/api/exchanges/{id}", id).with(refused.getKey())).andExpect(status().is(refused.getValue()));
        }

        mvc.perform(put("/api/exchanges/{id}", inspected).with(owner).contentType(MediaType.APPLICATION_JSON).content(edit))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("https://dropflow-hub.local/problems/exchange-locked"));
        mvc.perform(delete("/api/exchanges/{id}", inspected).with(owner)).andExpect(status().isConflict());

        // The order no longer allows the new quantity: refused, and nothing changes
        when(orderVerifier.check(anyString(), anyString(), any(), anyInt()))
                .thenReturn(new OrderAnswer(OrderCheck.QUANTITY_EXCEEDED, null));
        mvc.perform(put("/api/exchanges/{id}", id).with(owner).contentType(MediaType.APPLICATION_JSON)
                .content(edit.replace("2", "9"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/exchanges/{id}", id).with(owner)).andExpect(jsonPath("$.quantity").value(2));

        mvc.perform(delete("/api/exchanges/{id}", id).with(owner)).andExpect(status().isNoContent());
        mvc.perform(get("/api/exchanges/{id}", id).with(owner)).andExpect(status().isNotFound());
    }

    @Test
    void merchantOnlySeesAndCancelsItsOwnExchanges() throws Exception {
        long mine = create(user("merchant1", "MERCHANT", "mrc_007"), "ord_m1");
        long staff = create(user("agent1", "AGENT"), "ord_staff");

        mvc.perform(get("/api/exchanges/{id}", mine).with(user("merchant1", "MERCHANT", "mrc_007")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.merchantId").value("mrc_007")); // body said mrc_999
        mvc.perform(get("/api/exchanges").with(user("merchant1", "MERCHANT", "mrc_007")))
                .andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/api/exchanges").param("merchantId", "mrc_999").with(user("merchant1", "MERCHANT", "mrc_007")))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].merchantId").value("mrc_007"));

        mvc.perform(get("/api/exchanges/{id}", mine).with(user("merchant2", "ECOMMERCANT", "mrc_008")))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/exchanges/{id}/cancel", mine).with(user("merchant2", "ECOMMERCANT", "mrc_008"))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isNotFound());
        mvc.perform(put("/api/exchanges/{id}/cancel", mine).with(user("merchant1", "MERCHANT", "mrc_007"))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/exchanges/{id}", mine).with(user("merchant1", "MERCHANT", "mrc_007")))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.decidedBy").value("merchant1"));

        mvc.perform(get("/api/exchanges").with(user("support1", "SUPPORT"))).andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(get("/api/exchanges/{id}", staff).with(user("admin1", "ADMIN"))).andExpect(status().isOk());
    }
}
