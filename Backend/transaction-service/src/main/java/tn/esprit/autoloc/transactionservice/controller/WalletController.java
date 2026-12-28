package tn.esprit.autoloc.transactionservice.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.esprit.autoloc.transactionservice.dto.WalletResponseDTO;
import tn.esprit.autoloc.transactionservice.security.WalletAccess;
import tn.esprit.autoloc.transactionservice.service.WalletService;

@RestController
@RequestMapping("/api/wallets")
@Tag(name = "Wallets", description = "Solde et gains nets d'un marchand ou d'un fournisseur.")
@SecurityRequirement(name = "keycloakBearer")
public class WalletController {

    private final WalletService walletService;
    private final WalletAccess walletAccess;

    public WalletController(WalletService walletService, WalletAccess walletAccess) {
        this.walletService = walletService;
        this.walletAccess = walletAccess;
    }

    @GetMapping("/{ownerId}")
    @Operation(summary = "Consulter solde et gains nets", description = "Un marchand ou un fournisseur ne voit que son wallet.")
    public WalletResponseDTO wallet(@PathVariable String ownerId, Authentication authentication) {
        if (walletAccess.ownsMerchant(authentication, ownerId)) {
            return walletService.getMerchantWallet(ownerId);
        }
        if (walletAccess.ownsSupplier(authentication, ownerId)) {
            return walletService.getSupplierWallet(ownerId);
        }
        if (walletAccess.isStaff(authentication)) {
            return walletService.getWallet(ownerId);
        }
        throw new AccessDeniedException("This wallet belongs to someone else");
    }
}
