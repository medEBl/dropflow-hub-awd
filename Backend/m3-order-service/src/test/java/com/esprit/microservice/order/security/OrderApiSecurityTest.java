package com.esprit.microservice.order.security;

import com.esprit.microservice.order.controller.OrderController;
import com.esprit.microservice.order.dto.CallRequest;
import com.esprit.microservice.order.dto.OrderRequest;
import com.esprit.microservice.order.enums.CallOutcome;
import com.esprit.microservice.order.enums.OrderStatus;
import com.esprit.microservice.order.exception.ResourceNotFoundException;
import com.esprit.microservice.order.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Qui a le droit de faire quoi (section 1.1 de m3.md), avec la vraie SecurityConfig.
// Keycloak est remplace par un faux JwtDecoder : le "token" est juste un nom d'utilisateur,
// et le faux decodeur rend les memes informations (claims) que le realm dropflow.
@WebMvcTest(OrderController.class)
@Import({SecurityConfig.class, AuthErrorHandlers.class, CurrentUser.class})
class OrderApiSecurityTest {

    private static final Map<String, String> ROLES = Map.of("agent1", "AGENT", "admin1", "ADMIN", "logistic1", "LOGISTICS",
            "support1", "SUPPORT", "merchant1", "MERCHANT", "supplier1", "SUPPLIER", "finance1", "FINANCE_AGENT", "service-m5", "SERVICE");

    private static final String ORDER = """
            {"merchantId":"mrc_autre","customer":{"fullName":"Amira","phone":"+21620111222","address":"5 rue Test"},
             "items":[{"productId":"prd_1","variantSku":"HOOD-BLK-M","quantity":1,"supplierPrice":34.5,"sellingPrice":59}]}""";

    @Autowired private MockMvc mvc;
    @MockitoBean private OrderService orderService;
    @MockitoBean private JwtDecoder jwtDecoder;

    @BeforeEach
    void fakeKeycloak() {
        when(jwtDecoder.decode(anyString())).thenAnswer(call -> {
            String username = call.getArgument(0);
            if (!ROLES.containsKey(username)) {
                throw new BadJwtException("token invalide");
            }
            Jwt.Builder token = Jwt.withTokenValue(username).header("alg", "RS256").subject("sub-" + username)
                    .claim("preferred_username", username)
                    .claim("realm_access", Map.of("roles", List.of(ROLES.get(username), "offline_access")));
            return ("merchant1".equals(username) ? token.claim("merchant_id", "mrc_007") : token).build();
        });
    }

    private ResultActions send(String username, String method, String path, String body) throws Exception {
        return mvc.perform(request(HttpMethod.valueOf(method), path).header("Authorization", "Bearer " + username)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    @DisplayName("Sans token, ou avec un mauvais token : 401 au format d'erreur de M3")
    void noTokenIs401() throws Exception {
        mvc.perform(get("/api/orders")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401)).andExpect(jsonPath("$.detail").isNotEmpty())
                .andExpect(jsonPath("$.instance").value("/api/orders"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        send("inconnu", "GET", "/api/orders", "").andExpect(status().isUnauthorized());
        verifyNoInteractions(orderService);
    }

    // Une ligne = une action, puis les roles autorises ; tous les autres doivent recevoir 403
    @ParameterizedTest(name = "{0} {1} : {3}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            GET  | /api/orders           | {}                             | agent1 admin1 support1 merchant1 logistic1 finance1 service-m5
            GET  | /api/orders/1         | {}                             | agent1 admin1 support1 merchant1 logistic1 finance1 service-m5
            GET  | /api/orders/1/history | {}                             | agent1 admin1 support1 merchant1 logistic1 finance1 service-m5
            GET  | /api/orders/queue     | {}                             | agent1 admin1
            POST | /api/orders/1/calls   | {"outcome":"ANSWERED"}         | agent1 admin1
            PUT  | /api/orders/1/confirm | {"verifiedAddress":"Tunis"}    | agent1 admin1
            PUT  | /api/orders/1/cancel  | {"reason":"refus"}             | agent1 admin1
            PUT  | /api/orders/1/close   | {}                             | logistic1 admin1
            DELETE | /api/orders/1       | {}                             | agent1 admin1 merchant1
            """)
    @DisplayName("Chaque action n'est ouverte qu'a ses roles")
    void rolesPerAction(String method, String path, String body, String allowed) throws Exception {
        when(orderService.takeNextFromQueue(any())).thenReturn(Optional.empty());
        for (String username : ROLES.keySet()) {
            int code = send(username, method, path, body).andReturn().getResponse().getStatus();
            if (List.of(allowed.split(" ")).contains(username)) {
                assertThat(code).as("%s doit etre autorise", username).isBetween(200, 299);
            } else {
                assertThat(code).as("%s doit etre refuse", username).isEqualTo(403);
            }
        }
    }

    @Test
    @DisplayName("Creation : MERCHANT, AGENT et ADMIN seulement")
    void rolesForCreation() throws Exception {
        for (String username : List.of("merchant1", "agent1", "admin1")) {
            send(username, "POST", "/api/orders", ORDER).andExpect(status().isCreated());
        }
        for (String username : List.of("logistic1", "support1", "supplier1")) {
            send(username, "POST", "/api/orders", ORDER).andExpect(status().isForbidden());
        }
    }

    @Test
    @DisplayName("Un marchand est limite a son merchant_id, meme s'il en demande un autre")
    void aMerchantIsLimitedToItsOwnData() throws Exception {
        send("merchant1", "GET", "/api/orders?status=CONFIRMED&merchantId=mrc_autre", "").andExpect(status().isOk());
        send("merchant1", "GET", "/api/orders/1", "").andExpect(status().isOk());
        send("merchant1", "GET", "/api/orders/1/history", "").andExpect(status().isOk());
        send("merchant1", "POST", "/api/orders", ORDER).andExpect(status().isCreated());

        verify(orderService).findAll(OrderStatus.CONFIRMED, "mrc_007");
        verify(orderService).getById(1L, Optional.of("mrc_007"));
        verify(orderService).getHistory(1L, Optional.of("mrc_007"));
        assertThat(createdFor()).isEqualTo("mrc_007");
    }

    @Test
    @DisplayName("Le personnel voit tous les marchands et choisit le marchand d'une commande")
    void staffIsNotLimited() throws Exception {
        send("agent1", "GET", "/api/orders", "").andExpect(status().isOk());
        send("agent1", "GET", "/api/orders/1", "").andExpect(status().isOk());
        send("agent1", "POST", "/api/orders", ORDER).andExpect(status().isCreated());

        verify(orderService).findAll(null, null);
        verify(orderService).getById(1L, Optional.empty());
        assertThat(createdFor()).isEqualTo("mrc_autre");
    }

    @Test
    @DisplayName("M5 (jeton SERVICE) et l agent financier lisent toute commande, sans pouvoir la modifier")
    void m5AndTheFinanceAgentOnlyRead() throws Exception {
        for (String caller : List.of("service-m5", "finance1")) {
            send(caller, "GET", "/api/orders/1", "").andExpect(status().isOk());
            send(caller, "PUT", "/api/orders/1/close", "{}").andExpect(status().isForbidden());
            send(caller, "POST", "/api/orders", ORDER).andExpect(status().isForbidden());
        }
        verify(orderService, org.mockito.Mockito.times(2)).getById(1L, Optional.empty());
    }

    private String createdFor() {
        ArgumentCaptor<OrderRequest> created = ArgumentCaptor.forClass(OrderRequest.class);
        verify(orderService).create(created.capture());
        return created.getValue().merchantId();
    }

    @Test
    @DisplayName("L'agent enregistre est celui du token, pas celui ecrit dans la requete")
    void theAgentComesFromTheToken() throws Exception {
        send("agent1", "POST", "/api/orders/1/calls", "{\"agentId\":\"un_autre\",\"outcome\":\"NO_ANSWER\"}")
                .andExpect(status().isCreated());

        verify(orderService).registerCall(eq(1L), eq(new CallRequest("agent1", CallOutcome.NO_ANSWER)));
    }

    @Test
    @DisplayName("Champs invalides : 400, le service n'est pas appele")
    void invalidBodyIs400() throws Exception {
        send("agent1", "POST", "/api/orders", "{\"merchantId\":\"\",\"items\":[]}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        verifyNoInteractions(orderService);
    }

    @Test
    @DisplayName("Erreur metier : Problem Details (title, status, detail, instance)")
    void businessErrorsAreProblemDetails() throws Exception {
        when(orderService.getById(any(), any())).thenThrow(new ResourceNotFoundException("Commande introuvable : 9"));

        send("agent1", "GET", "/api/orders/9", "").andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Not Found"))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("Commande introuvable : 9"))
                .andExpect(jsonPath("$.instance").value("/api/orders/9"));
    }

    @Test
    @DisplayName("Modification : MERCHANT (limite a son merchant_id), AGENT et ADMIN seulement")
    void rolesForUpdate() throws Exception {
        for (String username : List.of("merchant1", "agent1", "admin1")) {
            send(username, "PUT", "/api/orders/1", ORDER).andExpect(status().isOk());
        }
        for (String username : List.of("logistic1", "support1", "supplier1", "finance1", "service-m5")) {
            send(username, "PUT", "/api/orders/1", ORDER).andExpect(status().isForbidden());
        }
        verify(orderService).update(eq(1L), any(), eq(Optional.of("mrc_007")));
        verify(orderService, org.mockito.Mockito.times(2)).update(eq(1L), any(), eq(Optional.empty()));
    }
}
