package tn.esprit.autoloc.transactionservice.controller;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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
import tn.esprit.autoloc.transactionservice.security.AuthErrorHandlers;
import tn.esprit.autoloc.transactionservice.security.WalletAccess;
import tn.esprit.autoloc.transactionservice.dto.PayoutResponseDTO;
import tn.esprit.autoloc.transactionservice.dto.WalletResponseDTO;
import tn.esprit.autoloc.transactionservice.enums.PayoutStatus;
import tn.esprit.autoloc.transactionservice.exception.DependencyUnavailableException;
import tn.esprit.autoloc.transactionservice.exception.InvalidPayoutStatusTransitionException;
import tn.esprit.autoloc.transactionservice.exception.OrderAlreadySettledException;
import tn.esprit.autoloc.transactionservice.service.CommissionService;
import tn.esprit.autoloc.transactionservice.service.DeliveredOrderService;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = {FinancialTransactionController.class, SettlementController.class, TransactionController.class,
                WalletController.class, PayoutController.class},
        properties = {
                "spring.security.oauth2.resourceserver.jwt.issuer-uri=https://issuer.test/realms/dropflow",
                "dropflow.delivery.api-token=test-delivery-token",
                "spring.cloud.config.enabled=false"
        })
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import({SecurityConfig.class, ApiExceptionHandler.class, TrustedDeliverySource.class, WalletAccess.class,
        AuthErrorHandlers.class})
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
    DeliveredOrderService deliveredOrderService;
    @MockitoBean
    CommissionService commissionService;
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
    void issuerAndRoleAreValidatedAndMerchantCannotReadCommissions() throws Exception {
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
    void merchantAndSupplierCannotReadWalletsOfSomeoneElse() throws Exception {
        mvc.perform(get("/api/transactions/merchant/42/wallet")
                        .header("Authorization", "Bearer " + token(TEST_KEYS, "merchant-sub", "MERCHANT", "merchant_id", "mrc_007")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/transactions/supplier/17/wallet")
                        .header("Authorization", "Bearer " + token(TEST_KEYS, "supplier-sub", "SUPPLIER", "supplier_id", "sup_001")))
                .andExpect(status().isForbidden());

        verifyNoInteractions(walletService);
    }

    @Test
    void ownersReadTheirWalletAndTheFinanceAgentReadsAnyWallet() throws Exception {
        when(walletService.getMerchantWallet("mrc_007")).thenReturn(new WalletResponseDTO());
        mvc.perform(get("/api/wallets/mrc_007")
                        .header("Authorization", "Bearer " + token(TEST_KEYS, "sub", "MERCHANT", "merchant_id", "mrc_007")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/wallets/mrc_008")
                        .header("Authorization", "Bearer " + token(TEST_KEYS, "sub", "MERCHANT", "merchant_id", "mrc_007")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/settlements/merchant/mrc_008")
                        .header("Authorization", "Bearer " + token(TEST_KEYS, "sub", "MERCHANT", "merchant_id", "mrc_007")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/wallets/sup_001")
                        .header("Authorization", "Bearer " + token(TEST_KEYS, "fin", "FINANCE_AGENT", null, null)))
                .andExpect(status().isOk());
        verify(walletService).getWallet("sup_001");
    }

    @Test
    void payoutIsRequestedForTheTokensMerchantAndApprovedOnlyByFinance() throws Exception {
        String body = "{\"amount\":50,\"idempotencyKey\":\"key-1\"}";
        when(payoutService.requestPayout(eq("mrc_007"), any())).thenReturn(new PayoutResponseDTO());
        String merchant = "Bearer " + token(TEST_KEYS, "sub", "MERCHANT", "merchant_id", "mrc_007");
        String finance = "Bearer " + token(TEST_KEYS, "fin", "FINANCE_AGENT", null, null);

        mvc.perform(post("/api/payouts").header("Authorization", merchant)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
        verify(payoutService).requestPayout(eq("mrc_007"), any());
        mvc.perform(post("/api/payouts").header("Authorization", finance)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());

        mvc.perform(put("/api/payouts/3/approve").header("Authorization", merchant)).andExpect(status().isForbidden());
        mvc.perform(put("/api/payouts/3/approve").header("Authorization", finance)).andExpect(status().isOk());
        verify(payoutService).decide(3L, PayoutStatus.APPROVED, null);

        mvc.perform(get("/api/payouts").header("Authorization", merchant)).andExpect(status().isOk());
        verify(payoutService).list("mrc_007", null);
        mvc.perform(get("/api/payouts?status=REQUESTED").header("Authorization", finance)).andExpect(status().isOk());
        verify(payoutService).list(null, PayoutStatus.REQUESTED);
    }

    @Test
    void approvingAPayoutAlreadyDecidedAnswers409() throws Exception {
        String finance = "Bearer " + token(TEST_KEYS, "fin", "FINANCE_AGENT", null, null);
        when(payoutService.decide(3L, PayoutStatus.APPROVED, null))
                .thenThrow(new InvalidPayoutStatusTransitionException("Payout is already APPROVED"));

        mvc.perform(put("/api/payouts/3/approve").header("Authorization", finance)).andExpect(status().isConflict());
    }

    @Test
    void calculateAnswers409ForAReplayAnd503WhenM1IsDown() throws Exception {
        String finance = "Bearer " + token(TEST_KEYS, "fin", "FINANCE_AGENT", null, null);
        when(deliveredOrderService.settle(eq(1L), any(), any())).thenThrow(new OrderAlreadySettledException("done"));
        when(deliveredOrderService.settle(eq(2L), any(), any())).thenThrow(new DependencyUnavailableException("M1"));

        for (var expected : Map.of(1, 409, 2, 503, 3, 201).entrySet()) {
            mvc.perform(post("/api/settlements/calculate").header("Authorization", finance)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"orderId\":" + expected.getKey() + ",\"codCollected\":129}"))
                    .andExpect(status().is(expected.getValue()));
        }
        mvc.perform(post("/api/settlements/calculate")
                        .header("Authorization", "Bearer " + token(TEST_KEYS, "sub", "MERCHANT", "merchant_id", "mrc_007"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"orderId\":3,\"codCollected\":129}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void everyErrorSaysWhatIsWrong() throws Exception {
        String merchant = "Bearer " + token(TEST_KEYS, "sub", "MERCHANT", "merchant_id", "mrc_007");
        String finance = "Bearer " + token(TEST_KEYS, "fin", "FINANCE_AGENT", null, null);
        when(settlementService.findSettlement(99L)).thenReturn(Optional.empty());

        mvc.perform(get("/api/payouts")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401)).andExpect(jsonPath("$.message").isNotEmpty());
        mvc.perform(get("/api/settlements/99").header("Authorization", merchant)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").isNotEmpty());
        mvc.perform(get("/api/settlements/99").header("Authorization", finance)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("No settlement for order 99"));
        mvc.perform(get("/api/settlements/abc").header("Authorization", finance)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void aMerchantEditsAndCancelsItsOwnPayoutAndOnlyStaffChangesRules() throws Exception {
        String merchant = "Bearer " + token(TEST_KEYS, "sub", "MERCHANT", "merchant_id", "mrc_007");
        String finance = "Bearer " + token(TEST_KEYS, "fin", "FINANCE_AGENT", null, null);
        String account = "{\"paymentMethod\":\"BANK_TRANSFER\",\"paymentDetails\":\"RIB 1\"}";
        String rule = "{\"type\":\"MARGIN\",\"rate\":0.12,\"validFrom\":\"2099-01-01\"}";

        mvc.perform(put("/api/payouts/3").header("Authorization", merchant)
                .contentType(MediaType.APPLICATION_JSON).content(account)).andExpect(status().isOk());
        verify(payoutService).updateAccount(eq(3L), eq("mrc_007"), any());
        mvc.perform(put("/api/payouts/3").header("Authorization", merchant)
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(delete("/api/payouts/3").header("Authorization", merchant)).andExpect(status().isNoContent());
        verify(payoutService).cancel(3L, "mrc_007");
        mvc.perform(delete("/api/payouts/3").header("Authorization", finance)).andExpect(status().isForbidden());
        mvc.perform(get("/api/payouts/3").header("Authorization", finance)).andExpect(status().isOk());
        verify(payoutService).get(3L, null);

        String rules = "/api/transactions/platform/commission-rules/5";
        mvc.perform(put(rules).header("Authorization", finance)
                .contentType(MediaType.APPLICATION_JSON).content(rule)).andExpect(status().isOk());
        mvc.perform(delete(rules).header("Authorization", finance)).andExpect(status().isNoContent());
        mvc.perform(delete(rules).header("Authorization", merchant)).andExpect(status().isForbidden());
        verify(commissionService, org.mockito.Mockito.times(1)).delete(5L);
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
