package com.dropflow.logistics.security;

import com.dropflow.logistics.event.OrderConfirmedEvent;
import com.dropflow.logistics.repository.ShipmentRepository;
import com.dropflow.logistics.service.LogisticsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Qui a le droit de faire quoi, avec la vraie SecurityConfig. Keycloak est remplacé par un faux JwtDecoder :
 * le "token" est un nom d'utilisateur, décodé avec les mêmes claims que le realm dropflow.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:logistics_security;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
        "management.endpoints.web.exposure.include=health,info,metrics"})
@AutoConfigureMockMvc
class LogisticsApiSecurityTest {

    private static final Map<String, String> ROLES = Map.of("logistic1", "LOGISTICS", "admin1", "ADMIN",
            "agent1", "AGENT", "support1", "SUPPORT", "finance1", "FINANCE_AGENT", "service-m5", "SERVICE",
            "merchant1", "MERCHANT", "supplier1", "SUPPLIER");

    @Autowired private MockMvc mvc;
    @Autowired private LogisticsService service;
    @Autowired private ShipmentRepository shipments;
    @MockitoBean private JwtDecoder jwtDecoder;
    @MockitoBean private RabbitTemplate rabbitTemplate;

    private long mine;      // colis de merchant1 (mrc_007)
    private long other;     // colis d'un autre marchand

    @BeforeEach
    void setUp() {
        when(jwtDecoder.decode(anyString())).thenAnswer(call -> {
            String user = call.getArgument(0);
            if (!ROLES.containsKey(user)) {
                throw new BadJwtException("invalid token");
            }
            Jwt.Builder jwt = Jwt.withTokenValue(user).header("alg", "none").subject("sub-" + user)
                    .claim("preferred_username", user)
                    .claim("realm_access", Map.of("roles", List.of(ROLES.get(user))));
            return user.equals("merchant1") ? jwt.claim("merchant_id", "mrc_007").build() : jwt.build();
        });
        shipments.deleteAll();
        service.createShipmentForOrder(order(1, "mrc_007"));
        service.createShipmentForOrder(order(2, "mrc_008"));
        mine = idOfOrder(1);
        other = idOfOrder(2);
    }

    private static OrderConfirmedEvent order(long id, String merchantId) {
        return new OrderConfirmedEvent("ORDER_CONFIRMED", id, merchantId, "prd_1", "SKU-1", null, new BigDecimal("50.00"), null);
    }

    private long idOfOrder(long orderId) {
        return shipments.findAll().stream().filter(s -> s.getOrderId() == orderId).findFirst().orElseThrow().getId();
    }

    private ResultActions as(String user, HttpMethod method, String url, String body) throws Exception {
        return mvc.perform(request(method, url).header("Authorization", "Bearer " + user)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void withoutValidTokenTheAnswerIs401() throws Exception {
        mvc.perform(get("/api/logistics/parcels")).andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer realm=\"dropflow\""))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401));
        as("forged", HttpMethod.GET, "/api/logistics/parcels", "").andExpect(status().isUnauthorized());
    }

    @Test
    void healthAndSwaggerStayPublic() throws Exception {
        mvc.perform(get("/api/logistics/v3/api-docs")).andExpect(status().isOk());
        mvc.perform(get("/actuator/info")).andExpect(status().isOk());
        mvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
    }

    /** Actions : 404 (id inconnu) prouve que la requête a passé la sécurité. */
    @ParameterizedTest
    @CsvSource({
            "logistic1, 404", "admin1, 404", "agent1, 403", "support1, 403",
            "finance1, 403", "service-m5, 403", "merchant1, 403", "supplier1, 403"})
    void onlyLogisticsAndAdminActOnParcels(String user, int expected) throws Exception {
        String pack = "{\"logisticsAgentId\":\"x\",\"carrierName\":\"Aramex\",\"packageWeightGrams\":450}";
        as(user, HttpMethod.PUT, "/api/logistics/pickups/999/collect", "{}").andExpect(status().is(expected));
        as(user, HttpMethod.POST, "/api/logistics/parcels/999/pack", pack).andExpect(status().is(expected));
        as(user, HttpMethod.PUT, "/api/logistics/parcels/999/ship", "").andExpect(status().is(expected));
        as(user, HttpMethod.PUT, "/api/logistics/parcels/999/deliver", "{}").andExpect(status().is(expected));
        as(user, HttpMethod.PUT, "/api/logistics/parcels/999/fail", "{\"reason\":\"x\"}").andExpect(status().is(expected));
        as(user, HttpMethod.GET, "/api/logistics/parcels/999/label", "").andExpect(status().is(expected));
        as(user, HttpMethod.GET, "/api/logistics/parcels/999/recipient", "").andExpect(status().is(expected));
        as(user, HttpMethod.DELETE, "/api/logistics/carriers/999", "").andExpect(status().is(expected));
        as(user, HttpMethod.GET, "/api/logistics/pickups", "").andExpect(status().is(expected == 404 ? 200 : 403));
    }

    @ParameterizedTest
    @CsvSource({"logistic1", "admin1", "agent1", "support1", "finance1", "service-m5"})
    void staffReadsAllParcels(String user) throws Exception {
        as(user, HttpMethod.GET, "/api/logistics/parcels", "").andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        as(user, HttpMethod.GET, "/api/logistics/parcels/" + other, "").andExpect(status().isOk());
    }

    @Test
    void merchantSeesOnlyItsOwnParcels() throws Exception {
        as("merchant1", HttpMethod.GET, "/api/logistics/parcels", "").andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].merchantId").value("mrc_007"));
        as("merchant1", HttpMethod.GET, "/api/logistics/parcels/" + mine, "").andExpect(status().isOk());
        as("merchant1", HttpMethod.GET, "/api/logistics/parcels/" + other, "").andExpect(status().isNotFound());
        as("supplier1", HttpMethod.GET, "/api/logistics/parcels", "").andExpect(status().isForbidden());
    }

    @Test
    void theAgentIsTheOneOfTheToken() throws Exception {
        long pickupId = shipments.findById(mine).orElseThrow().getPickup().getId();
        as("logistic1", HttpMethod.PUT, "/api/logistics/pickups/" + pickupId + "/collect",
                "{\"logisticsAgentId\":\"someone_else\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.collectedBy").value("logistic1"));
    }
}
