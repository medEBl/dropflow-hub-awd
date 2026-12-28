package tn.esprit.autoloc.transactionservice.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.autoloc.transactionservice.service.PlatformCommissionService;
import tn.esprit.autoloc.transactionservice.service.RefundService;
import tn.esprit.autoloc.transactionservice.service.SettlementService;
import tn.esprit.autoloc.transactionservice.service.TransactionService;
import tn.esprit.autoloc.transactionservice.service.WalletService;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "dropflow.delivery.api-token=test-only-delivery-token",
        "dropflow.m5.wallet-access-enabled=true"
})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
class KeycloakSecurityHttpIntegrationTest {

    private static final String TEST_KID = "m5-it-key";
    private static final KeyPair TEST_KEYS = generateKeyPair();
    private static final KeyPair OTHER_KEYS = generateKeyPair();
    private static final AtomicInteger JWKS_REQUESTS = new AtomicInteger();
    private static final HttpServer JWKS_SERVER = startJwksServer();
    private static final String ISSUER = issuer();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private WalletService walletService;

    @MockitoBean
    private PlatformCommissionService platformCommissionService;

    @MockitoBean
    private RefundService refundService;

    @MockitoBean
    private SettlementService settlementService;

    @MockitoBean
    private TransactionService transactionService;

    @DynamicPropertySource
    static void keycloakProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> ISSUER);
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> jwksUri());
    }

    @AfterAll
    static void stopJwksServer() {
        JWKS_SERVER.stop(0);
    }

    @Test
    void fetchesJwksAndValidatesSignatureIssuerExpiryAndRealmRoles() throws Exception {
        mvc.perform(get("/api/transactions/platform/commissions")
                        .header("Authorization", bearer(token(TEST_KEYS, "admin-sub", "ADMIN", null, null))))
                .andExpect(status().isOk());

        mvc.perform(get("/api/transactions/platform/commissions")
                        .header("Authorization", bearer(token(TEST_KEYS, "merchant-sub", "MERCHANT", null, null))))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/transactions/platform/commissions")
                        .header("Authorization", bearer(token(TEST_KEYS, "supplier-sub", "SUPPLIER", null, null))))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/transactions/platform/commissions")
                        .header("Authorization", bearer(token(OTHER_KEYS, "forged-sub", "ADMIN", null, null))))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/transactions/platform/commissions")
                        .header("Authorization", bearer(token(TEST_KEYS, "wrong-issuer", "ADMIN", null, null,
                                "https://wrong-issuer.invalid/realms/dropflow"))))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/transactions/platform/commissions")
                        .header("Authorization", bearer(expiredToken())))
                .andExpect(status().isUnauthorized());

        assertTrue(JWKS_REQUESTS.get() > 0, "The resource server should retrieve signing keys over HTTP");
    }

    @Test
    @Transactional
    void persistedMerchantAndSupplierMappingsControlWalletAccess() throws Exception {
        long merchantId = Math.abs(System.nanoTime());
        long supplierId = merchantId + 1;
        String merchantSub = "merchant-sub-" + UUID.randomUUID();
        String supplierSub = "supplier-sub-" + UUID.randomUUID();
        String keycloakMerchantId = "merchant-test-" + UUID.randomUUID();
        String keycloakSupplierId = "supplier-test-" + UUID.randomUUID();

        insertMerchantWalletAndMapping(merchantId, merchantSub, keycloakMerchantId);
        insertSupplierWalletAndMapping(supplierId, supplierSub, keycloakSupplierId);

        mvc.perform(get("/api/transactions/merchant/{id}/wallet", merchantId)
                        .header("Authorization", bearer(token(TEST_KEYS, merchantSub, "MERCHANT",
                                "merchant_id", keycloakMerchantId))))
                .andExpect(status().isOk());
        verify(walletService).getMerchantWallet(merchantId);

        mvc.perform(get("/api/transactions/merchant/{id}/wallet", merchantId + 10)
                        .header("Authorization", bearer(token(TEST_KEYS, merchantSub, "MERCHANT",
                                "merchant_id", keycloakMerchantId))))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/transactions/supplier/{id}/wallet", supplierId)
                        .header("Authorization", bearer(token(TEST_KEYS, supplierSub, "SUPPLIER",
                                "supplier_id", keycloakSupplierId))))
                .andExpect(status().isOk());
        verify(walletService).getSupplierWallet(supplierId);

        mvc.perform(get("/api/transactions/supplier/{id}/wallet", supplierId + 10)
                        .header("Authorization", bearer(token(TEST_KEYS, supplierSub, "SUPPLIER",
                                "supplier_id", keycloakSupplierId))))
                .andExpect(status().isForbidden());
    }

    @Test
    void nonAdminCannotRefundAndRefundServiceIsNotInvoked() throws Exception {
        mvc.perform(post("/api/transactions/refunds")
                        .header("Authorization", bearer(token(TEST_KEYS, "merchant-sub", "MERCHANT", null, null)))
                        .contentType("application/json")
                        .content("{\"orderId\":1}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(refundService);
    }

    @Test
    void deliveryRoutesRequireTrustedDeliveryTokenThroughTheHttpSecurityChain() throws Exception {
        String settlement = """
                {"orderId":1,"supplierId":2,"merchantId":3,
                 "supplierPrice":20.00,"sellingPrice":35.00,"orderStatus":"DELIVERED"}
                """;
        String deliveredOrder = """
                {"orderId":1,"supplierId":2,"merchantId":3,
                 "supplierPrice":20.00,"sellingPrice":35.00}
                """;

        mvc.perform(post("/api/settlements")
                        .contentType("application/json")
                        .content(settlement))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/transactions/settlements")
                        .contentType("application/json")
                        .content(settlement))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/transactions/settlements/delivered")
                        .contentType("application/json")
                        .content(deliveredOrder))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/settlements")
                        .header("X-Dropflow-Delivery-Token", "test-only-delivery-token")
                        .contentType("application/json")
                        .content(settlement))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/transactions/settlements")
                        .header("X-Dropflow-Delivery-Token", "test-only-delivery-token")
                        .contentType("application/json")
                        .content(settlement))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/transactions/settlements/delivered")
                        .header("X-Dropflow-Delivery-Token", "test-only-delivery-token")
                        .contentType("application/json")
                        .content(deliveredOrder))
                .andExpect(status().isOk());

        verify(settlementService, org.mockito.Mockito.times(2)).processSettlement(any());
        verify(transactionService).processDeliveredOrder(any());
    }

    private void insertMerchantWalletAndMapping(long id, String subject, String keycloakId) {
        jdbcTemplate.update("""
                insert into merchant_wallets
                    (merchant_id, total_earnings, available_balance, created_at, updated_at)
                values (?, 0.00, 0.00, current_timestamp, current_timestamp)
                """, id);
        jdbcTemplate.update("""
                insert into merchant_wallet_identity_mappings
                    (keycloak_subject, keycloak_merchant_id, merchant_id)
                values (?, ?, ?)
                """, subject, keycloakId, id);
    }

    private void insertSupplierWalletAndMapping(long id, String subject, String keycloakId) {
        jdbcTemplate.update("""
                insert into supplier_wallets
                    (supplier_id, total_earnings, available_balance, created_at, updated_at)
                values (?, 0.00, 0.00, current_timestamp, current_timestamp)
                """, id);
        jdbcTemplate.update("""
                insert into supplier_wallet_identity_mappings
                    (keycloak_subject, keycloak_supplier_id, supplier_id)
                values (?, ?, ?)
                """, subject, keycloakId, id);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String token(KeyPair keys, String subject, String role, String claim, String value)
            throws Exception {
        return token(keys, subject, role, claim, value, ISSUER, Instant.now().plusSeconds(120));
    }

    private static String token(
            KeyPair keys, String subject, String role, String claim, String value, String issuer) throws Exception {
        return token(keys, subject, role, claim, value, issuer, Instant.now().plusSeconds(120));
    }

    private static String expiredToken() throws Exception {
        return token(TEST_KEYS, "expired-sub", "ADMIN", null, null, ISSUER, Instant.now().minusSeconds(30));
    }

    private static String token(
            KeyPair keys, String subject, String role, String claim, String value, String issuer, Instant expiry)
            throws Exception {
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject(subject)
                .issueTime(Date.from(Instant.now().minusSeconds(5)))
                .expirationTime(Date.from(expiry))
                .claim("realm_access", Map.of("roles", List.of(role)));
        if (claim != null) {
            claims.claim(claim, value);
        }
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(TEST_KID).build(),
                claims.build());
        jwt.sign(new RSASSASigner((RSAPrivateKey) keys.getPrivate()));
        return jwt.serialize();
    }

    private static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static HttpServer startJwksServer() {
        try {
            RSAKey publicKey = new RSAKey.Builder((RSAPublicKey) TEST_KEYS.getPublic())
                    .keyID(TEST_KID)
                    .build();
            byte[] body = new JWKSet(publicKey).toString().getBytes(StandardCharsets.UTF_8);
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/realms/dropflow/protocol/openid-connect/certs", exchange -> {
                JWKS_REQUESTS.incrementAndGet();
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream output = exchange.getResponseBody()) {
                    output.write(body);
                } catch (IOException exception) {
                    throw new IllegalStateException("Unable to serve the test JWKS", exception);
                }
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static String issuer() {
        return "http://127.0.0.1:" + JWKS_SERVER.getAddress().getPort() + "/realms/dropflow";
    }

    private static String jwksUri() {
        return "http://127.0.0.1:" + JWKS_SERVER.getAddress().getPort()
                + "/realms/dropflow/protocol/openid-connect/certs";
    }
}
