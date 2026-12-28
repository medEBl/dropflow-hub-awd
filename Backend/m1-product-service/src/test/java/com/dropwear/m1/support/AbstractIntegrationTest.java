package com.dropwear.m1.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.dropwear.m1.domain.Product;
import com.dropwear.m1.domain.ProductVariant;
import com.dropwear.m1.domain.ProcessedOperation;
import com.dropwear.m1.domain.ReservationStatus;
import com.dropwear.m1.domain.StockDeduction;
import com.dropwear.m1.domain.StockMovement;
import com.dropwear.m1.domain.StockReservation;
import com.dropwear.m1.service.OrderCancellationService;

/**
 * Base des tests d'intégration : application complète (REST + sécurité JWT + MongoDB + RabbitMQ réels).
 * Ignorés (et signalés comme tels, jamais « réussis ») si Docker n'est pas disponible.
 */
@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)   // sinon chaque requête MockMvc est affichée en entier sur la sortie standard
@Testcontainers(disabledWithoutDocker = true)
public abstract class AbstractIntegrationTest {

    protected static final String EXCHANGE = "dropflow.events.topic";
    protected static final String DLX = "dropflow.events.dlx";
    protected static final String Q_ORDER_CANCELLED = "m1.orders.cancelled";
    protected static final String Q_ORDER_CANCELLED_DLQ = "m1.orders.cancelled.dlq";
    protected static final String Q_M7_STOCK_LOW = "m7.stock.low";

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        TestInfrastructure.register(registry);
    }

    /**
     * Espion partagé par TOUS les tests d'intégration : permet d'injecter des pannes dans le consommateur ORDER_CANCELLED.
     * Il est déclaré ici (et non dans une seule classe) pour que tous les tests partagent UN SEUL contexte Spring : deux
     * contextes vivants en même temps auraient chacun leur consommateur sur la même file et le broker répartirait les
     * messages entre eux.
     */
    @MockitoSpyBean protected OrderCancellationService cancellationService;

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;
    @Autowired protected MongoTemplate mongo;
    @Autowired protected AmqpAdmin amqpAdmin;

    @BeforeEach
    void cleanState() {
        for (Class<?> type : List.of(Product.class, StockReservation.class, StockMovement.class,
                StockDeduction.class, ProcessedOperation.class)) {
            mongo.remove(new Query(), type);   // vide les collections en gardant leurs index (SKU unique)
        }
        for (String queue : List.of(Q_ORDER_CANCELLED, Q_ORDER_CANCELLED_DLQ, Q_M7_STOCK_LOW, Q_M7_STOCK_LOW + ".dlq")) {
            amqpAdmin.purgeQueue(queue, false);
        }
    }

    // ------------------------------------------------------------------------------------------ identités JWT

    protected static RequestPostProcessor as(String subject, String... roles) {
        return jwt().jwt(j -> j.subject(subject).claim("realm_access", Map.of("roles", Arrays.asList(roles))))
                .authorities(Arrays.stream(roles).map(r -> new SimpleGrantedAuthority("ROLE_" + r))
                        .toArray(GrantedAuthority[]::new));
    }

    protected static RequestPostProcessor supplier(String id) {
        return as(id, "SUPPLIER");
    }

    protected static RequestPostProcessor merchant(String id) {
        return as(id, "MERCHANT");
    }

    protected static RequestPostProcessor service() {
        return as("order-service", "SERVICE");
    }

    protected static RequestPostProcessor admin() {
        return as("admin-1", "ADMIN");
    }

    // ------------------------------------------------------------------------------------------ données de test

    /** Publie un produit (une variante) via l'API REST et retourne son identifiant. */
    protected String createProduct(String supplierId, String sku, int stock, int lowStockThreshold) throws Exception {
        String body = """
                {"name":"Montre %s","brand":"Dropflow","category":"watches","currency":"TND",
                 "variants":[{"sku":"%s","wholesalePrice":129.900,"initialStock":%d,"lowStockThreshold":%d,
                              "attributes":{"color":"black"}}]}
                """.formatted(sku, sku, stock, lowStockThreshold);
        MvcResult result = mvc.perform(post("/api/products").with(supplier(supplierId))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    protected JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    protected ProductVariant variant(String productId, String sku) {
        Product product = mongo.findById(productId, Product.class);
        assertThat(product).as("produit %s", productId).isNotNull();
        return product.findVariant(sku).orElseThrow();
    }

    /**
     * Invariants de cohérence du stock d'un SKU, vérifiés directement en base :
     * physique = disponible + réservé ; aucun compteur négatif ;
     * réservé = somme des quantités restantes des réservations ACTIVE.
     */
    protected void assertStockConsistent(String productId, String sku) {
        ProductVariant v = variant(productId, sku);
        assertThat(v.getPhysicalStock()).as("physique >= 0").isGreaterThanOrEqualTo(0);
        assertThat(v.getReservedStock()).as("réservé >= 0").isGreaterThanOrEqualTo(0);
        assertThat(v.getAvailableStock()).as("disponible >= 0 (jamais de survente)").isGreaterThanOrEqualTo(0);
        assertThat(v.getPhysicalStock()).as("physique = disponible + réservé")
                .isEqualTo(v.getAvailableStock() + v.getReservedStock());
        List<StockReservation> active = mongo.find(new Query(Criteria.where("productId").is(productId)
                .and("variantSku").is(sku).and("status").is(ReservationStatus.ACTIVE)), StockReservation.class);
        assertThat(v.getReservedStock()).as("réservé = somme des restes des réservations ACTIVE")
                .isEqualTo(active.stream().mapToInt(StockReservation::getRemainingQty).sum());
    }
}
