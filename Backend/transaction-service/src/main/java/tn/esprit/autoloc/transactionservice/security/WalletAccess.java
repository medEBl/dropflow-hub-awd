package tn.esprit.autoloc.transactionservice.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Who may see which wallet. Owners are identified by the same text ids as in M1, M2 and M3: the Keycloak claims
 * merchant_id and supplier_id (the token's subject when the claim is missing, like M3). ADMIN and FINANCE_AGENT see all.
 */
@Component
public class WalletAccess {

    public boolean isStaff(Authentication authentication) {
        return hasRole(authentication, "ADMIN") || hasRole(authentication, "FINANCE_AGENT");
    }

    public boolean ownsMerchant(Authentication authentication, String merchantId) {
        return hasRole(authentication, "MERCHANT") && owns(authentication, "merchant_id", merchantId);
    }

    public boolean ownsSupplier(Authentication authentication, String supplierId) {
        return hasRole(authentication, "SUPPLIER") && owns(authentication, "supplier_id", supplierId);
    }

    public void requireMerchant(Authentication authentication, String merchantId) {
        if (!isStaff(authentication) && !ownsMerchant(authentication, merchantId)) {
            throw new AccessDeniedException("This merchant wallet belongs to someone else");
        }
    }

    public void requireSupplier(Authentication authentication, String supplierId) {
        if (!isStaff(authentication) && !ownsSupplier(authentication, supplierId)) {
            throw new AccessDeniedException("This supplier wallet belongs to someone else");
        }
    }

    public String merchantId(Authentication authentication) {
        return identity(authentication, "merchant_id");
    }

    private static boolean owns(Authentication authentication, String claim, String ownerId) {
        return ownerId != null && ownerId.equals(identity(authentication, claim));
    }

    private static String identity(Authentication authentication, String claim) {
        if (!(authentication instanceof JwtAuthenticationToken jwt)) {
            return null;
        }
        String value = jwt.getToken().getClaimAsString(claim);
        return value == null || value.isBlank() ? jwt.getToken().getSubject() : value;
    }

    private static boolean hasRole(Authentication authentication, String role) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> ("ROLE_" + role).equals(authority.getAuthority()));
    }
}
