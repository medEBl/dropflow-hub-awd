package tn.esprit.autoloc.transactionservice.controller;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import tn.esprit.autoloc.transactionservice.config.SecurityConfig;
import tn.esprit.autoloc.transactionservice.exception.ApiExceptionHandler;
import tn.esprit.autoloc.transactionservice.security.WalletIdentityAccess;
import tn.esprit.autoloc.transactionservice.service.PlatformCommissionService;
import tn.esprit.autoloc.transactionservice.service.PayoutService;
import tn.esprit.autoloc.transactionservice.service.RefundService;
import tn.esprit.autoloc.transactionservice.service.SettlementService;
import tn.esprit.autoloc.transactionservice.service.TransactionService;
import tn.esprit.autoloc.transactionservice.service.TrustedDeliverySource;
import tn.esprit.autoloc.transactionservice.service.WalletService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = {FinancialTransactionController.class, SettlementController.class, TransactionController.class},
        properties = {
                "spring.security.oauth2.resourceserver.jwt.issuer-uri=https://issuer.test/realms/dropflow",
                "dropflow.delivery.api-token=test-delivery-token",
                "dropflow.m5.wallet-access-enabled=true"
        })
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import({SecurityConfig.class, ApiExceptionHandler.class, TrustedDeliverySource.class})
class TransactionServiceSecurityWebTest {

    private static final String ISSUER = "https://issuer.test/realms/dropflow";
    private static final KeyPair TEST_KEYS = generateKeyPair();

    @Autowired
    MockMvc mvc;

    @MockitoBean
    SettlementService settlementService;
    @MockitoBean
    WalletService walletService;
    @MockitoBean
    PayoutService payoutService;
    @MockitoBean
    RefundService refundService;
    @MockitoBean
    PlatformCommissionService platformCommissionService;
    @MockitoBean
    TransactionService transactionService;
    @MockitoBean
    WalletIdentityAccess walletIdentityAccess;
    @MockitoBean
    JwtDecoder jwtDecoder;

    @BeforeEach
    void configureSignatureVerifyingDecoder() {
        NimbusJwtDecoder verifyingDecoder = NimbusJwtDecoder
                .withPublicKey((RSAPublicKey) TEST_KEYS.getPublic())
                .build();
        verifyingDecoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
        when(jwtDecoder.decode(any())).thenAnswer(invocation ->
                verifyingDecoder.decode(invocation.getArgument(0)));
    }

    @Test
    void missingAndBadSignatureTokensReceive401() throws Exception {
        mvc.perform(get("/api/transactions/platform/commissions"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/transactions/platform/commissions")
                        .header("Authorization", "Bearer " + token(TEST_KEYS, "admin", "ADMIN", null, null)))
                .andExpect(status().isOk());

        KeyPair attackerKeys = generateKeyPair();
        mvc.perform(get("/api/transactions/platform/commissions")
                        .header("Authorization", "Bearer " + token(attackerKeys, "admin", "ADMIN", null, null)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void issuerAndRoleAreValidatedAndOnlyAdminCanReadCommissions() throws Exception {
        mvc.perform(get("/api/transactions/platform/commissions")
                        .header("Authorization", "Bearer " + token(TEST_KEYS, "admin", "ADMIN", null, null,
                                "https://wrong-issuer.test/realms/dropflow")))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/transactions/platform/commissions")
                        .header("Authorization", "Bearer " + token(TEST_KEYS, "merchant", "MERCHANT", null, null)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/settlements/1")
                        .header("Authorization", "Bearer " + token(TEST_KEYS, "merchant", "MERCHANT", null, null)))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/transactions/platform/commissions")
                        .header("Authorization", "Bearer " + token(TEST_KEYS, "admin", "ADMIN", null, null)))
                .andExpect(status().isOk());
    }

    @Test
    void merchantAndSupplierCannotReadWalletsOutsideTheirPersistedIdentity() throws Exception {
        when(walletIdentityAccess.ownsMerchant(any(), eq(42L))).thenReturn(false);
        when(walletIdentityAccess.ownsSupplier(any(), eq(17L))).thenReturn(false);

        mvc.perform(get("/api/transactions/merchant/42/wallet")
                        .header("Authorization", "Bearer " + token(TEST_KEYS, "merchant-sub", "MERCHANT", "merchant_id", "mrc_007")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/transactions/supplier/17/wallet")
                        .header("Authorization", "Bearer " + token(TEST_KEYS, "supplier-sub", "SUPPLIER", "supplier_id", "sup_001")))
                .andExpect(status().isForbidden());

        verifyNoInteractions(walletService);
    }

    @Test
    void merchantCannotRequestRefund() throws Exception {
        mvc.perform(post("/api/transactions/refunds")
                        .header("Authorization", "Bearer " + token(TEST_KEYS, "merchant", "MERCHANT", null, null))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(refundService);
    }

    private static String token(KeyPair keys, String subject, String role, String claim, String value) throws Exception {
        return token(keys, subject, role, claim, value, ISSUER);
    }

    private static String token(
            KeyPair keys, String subject, String role, String claim, String value, String issuer) throws Exception {
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject(subject)
                .issueTime(Date.from(Instant.now()))
                .expirationTime(Date.from(Instant.now().plusSeconds(120)))
                .claim("realm_access", Map.of("roles", List.of(role)));
        if (claim != null) claims.claim(claim, value);
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).build(),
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

}
