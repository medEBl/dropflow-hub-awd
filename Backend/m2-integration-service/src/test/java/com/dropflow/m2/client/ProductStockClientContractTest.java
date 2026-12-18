package com.dropflow.m2.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.sun.net.httpserver.HttpServer;

/**
 * Contrat M2 → M1 avec le vrai client Feign (résolution par nom de service, décodage, circuit breaker),
 * contre un serveur HTTP local qui répond comme M1 (README §8.4) : 200 SkuLookupResponse, 404 SKU_NOT_FOUND, 500.
 */
@SpringBootTest(properties = {
        "dropflow.security.enabled=false",
        "spring.cloud.openfeign.circuitbreaker.enabled=true",
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"})
class ProductStockClientContractTest {

    private static final AtomicReference<String> lastAuthorization = new AtomicReference<>();
    private static final HttpServer fakeM1 = startFakeM1();

    @DynamicPropertySource
    static void m1Instance(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.discovery.client.simple.instances.m1-product-service[0].uri",
                () -> "http://localhost:" + fakeM1.getAddress().getPort());
    }

    @MockitoBean
    private OAuth2AuthorizedClientManager authorizedClientManager;

    @Autowired
    private ProductStockClient client;

    @AfterAll
    static void stop() {
        fakeM1.stop(0);
    }

    @Test
    void readsAKnownSkuAndSendsTheServiceToken() {
        when(authorizedClientManager.authorize(any())).thenReturn(serviceToken("jeton-service-test"));

        Optional<ProductStockClient.SkuLookup> lookup = client.findBySku("DW-TSHIRT-NOIR-M");

        assertThat(lookup).isPresent();
        assertThat(lookup.get().productId()).isEqualTo("prd_tshirt");
        assertThat(lookup.get().availableStock()).isEqualTo(25);
        assertThat(lookup.get().sellable()).isTrue();
        assertThat(lastAuthorization.get()).isEqualTo("Bearer jeton-service-test");
    }

    @Test
    void anUnknownSkuIsAnEmptyResultNotAFailure() {
        when(authorizedClientManager.authorize(any())).thenReturn(serviceToken("jeton-service-test"));

        assertThat(client.findBySku("INCONNU")).isEmpty();
    }

    @Test
    void aServerErrorBecomesProductServiceUnavailable() {
        when(authorizedClientManager.authorize(any())).thenReturn(serviceToken("jeton-service-test"));

        assertThatThrownBy(() -> client.findBySku("PANNE")).isInstanceOf(ProductServiceUnavailableException.class);
    }

    private static OAuth2AuthorizedClient serviceToken(String value) {
        ClientRegistration registration = ClientRegistration.withRegistrationId("keycloak")
                .clientId("m2-integration-service").authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .tokenUri("http://keycloak/token").build();
        OAuth2AccessToken token = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, value,
                Instant.now(), Instant.now().plusSeconds(300));
        return new OAuth2AuthorizedClient(registration, "m2-integration-service", token);
    }

    private static HttpServer startFakeM1() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/api/products/sku/", exchange -> {
                lastAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                String sku = exchange.getRequestURI().getPath().substring("/api/products/sku/".length());
                switch (sku) {
                    case "DW-TSHIRT-NOIR-M" -> reply(exchange, 200, """
                            {"productId":"prd_tshirt","sku":"DW-TSHIRT-NOIR-M","productName":"T-shirt","supplierId":"sup_1",
                             "productStatus":"ACTIVE","variantActive":true,"wholesalePrice":20.000,"currency":"TND","availableStock":25}""");
                    case "PANNE" -> reply(exchange, 500, "{\"title\":\"Internal Server Error\",\"status\":500}");
                    default -> reply(exchange, 404, "{\"title\":\"Not Found\",\"status\":404,\"code\":\"SKU_NOT_FOUND\"}");
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void reply(com.sun.net.httpserver.HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", status >= 400 ? "application/problem+json" : "application/json");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
