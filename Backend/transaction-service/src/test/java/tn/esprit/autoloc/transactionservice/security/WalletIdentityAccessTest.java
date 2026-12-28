package tn.esprit.autoloc.transactionservice.security;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WalletIdentityAccessTest {

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);

    @Test
    void merchantIdentityMustMatchSubjectTextClaimAndRequestedWallet() {
        WalletIdentityAccess access = new WalletIdentityAccess(true, jdbcTemplate);
        JwtAuthenticationToken authentication = authentication("keycloak-subject", "merchant_id", "mrc_007");
        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class),
                eq("keycloak-subject"), eq("mrc_007"), eq(42L))).thenReturn(false);

        assertFalse(access.ownsMerchant(authentication, 42L));
        verify(jdbcTemplate).queryForObject(anyString(), eq(Boolean.class), eq("keycloak-subject"), eq("mrc_007"), eq(42L));
    }

    @Test
    void existingMerchantMappingAllowsOnlyItsMatchedWallet() {
        WalletIdentityAccess access = new WalletIdentityAccess(true, jdbcTemplate);
        JwtAuthenticationToken authentication = authentication("keycloak-subject", "merchant_id", "mrc_007");
        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class),
                eq("keycloak-subject"), eq("mrc_007"), eq(42L))).thenReturn(true);
        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class),
                eq("keycloak-subject"), eq("mrc_007"), eq(43L))).thenReturn(false);

        assertTrue(access.ownsMerchant(authentication, 42L));
        assertFalse(access.ownsMerchant(authentication, 43L));
    }

    @Test
    void supplierIdentityRequiresPersistedMappingAndFeatureFlag() {
        WalletIdentityAccess disabled = new WalletIdentityAccess(false, jdbcTemplate);
        JwtAuthenticationToken authentication = authentication("keycloak-subject", "supplier_id", "sup_001");

        assertFalse(disabled.ownsSupplier(authentication, 17L));
        verifyNoInteractions(jdbcTemplate);

        WalletIdentityAccess enabled = new WalletIdentityAccess(true, jdbcTemplate);
        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class),
                eq("keycloak-subject"), eq("sup_001"), eq(17L))).thenReturn(true);
        assertTrue(enabled.ownsSupplier(authentication, 17L));
    }

    private static JwtAuthenticationToken authentication(String subject, String claim, String value) {
        Jwt jwt = Jwt.withTokenValue("not-used-for-signature-test")
                .header("alg", "RS256")
                .subject(subject)
                .claim(claim, value)
                .build();
        return new JwtAuthenticationToken(jwt);
    }
}
