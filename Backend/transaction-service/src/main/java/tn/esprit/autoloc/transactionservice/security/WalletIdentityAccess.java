package tn.esprit.autoloc.transactionservice.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class WalletIdentityAccess {

    private final boolean walletAccessEnabled;
    private final JdbcTemplate jdbcTemplate;

    public WalletIdentityAccess(
            @Value("${dropflow.m5.wallet-access-enabled:false}") boolean walletAccessEnabled,
            JdbcTemplate jdbcTemplate) {
        this.walletAccessEnabled = walletAccessEnabled;
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean ownsMerchant(Authentication authentication, Long requestedMerchantId) {
        if (!walletAccessEnabled || requestedMerchantId == null
                || !(authentication instanceof JwtAuthenticationToken jwtAuthentication)) {
            return false;
        }
        var jwt = jwtAuthentication.getToken();
        String subject = jwt.getSubject();
        String merchantClaim = jwt.getClaimAsString("merchant_id");
        return subject != null && merchantClaim != null
                && Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
                        select exists (
                            select 1 from merchant_wallet_identity_mappings
                            where keycloak_subject = ?
                              and keycloak_merchant_id = ?
                              and merchant_id = ?
                        )
                        """, Boolean.class, subject, merchantClaim, requestedMerchantId));
    }

    public boolean ownsSupplier(Authentication authentication, Long requestedSupplierId) {
        if (!walletAccessEnabled || requestedSupplierId == null
                || !(authentication instanceof JwtAuthenticationToken jwtAuthentication)) {
            return false;
        }
        var jwt = jwtAuthentication.getToken();
        String subject = jwt.getSubject();
        String supplierClaim = jwt.getClaimAsString("supplier_id");
        return subject != null && supplierClaim != null
                && Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
                        select exists (
                            select 1 from supplier_wallet_identity_mappings
                            where keycloak_subject = ?
                              and keycloak_supplier_id = ?
                              and supplier_id = ?
                        )
                        """, Boolean.class, subject, supplierClaim, requestedSupplierId));
    }
}
