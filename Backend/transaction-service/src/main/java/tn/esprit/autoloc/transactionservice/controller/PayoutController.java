package tn.esprit.autoloc.transactionservice.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tn.esprit.autoloc.transactionservice.dto.PayoutDecisionDTO;
import tn.esprit.autoloc.transactionservice.dto.PayoutRequestDTO;
import tn.esprit.autoloc.transactionservice.dto.PayoutResponseDTO;
import tn.esprit.autoloc.transactionservice.enums.PayoutStatus;
import tn.esprit.autoloc.transactionservice.security.WalletAccess;
import tn.esprit.autoloc.transactionservice.service.PayoutService;

import java.util.List;

@RestController
@RequestMapping("/api/payouts")
@Tag(name = "Payouts", description = "Demandes de retrait des marchands et décision du financier.")
@SecurityRequirement(name = "keycloakBearer")
public class PayoutController {

    private final PayoutService payoutService;
    private final WalletAccess walletAccess;

    public PayoutController(PayoutService payoutService, WalletAccess walletAccess) {
        this.payoutService = payoutService;
        this.walletAccess = walletAccess;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('MERCHANT')")
    @Operation(summary = "Demander un retrait de bénéfices", description = "Le marchand est celui du jeton. Le montant est réservé aussitôt.")
    public PayoutResponseDTO request(@Valid @RequestBody PayoutRequestDTO request, Authentication authentication) {
        return payoutService.requestPayout(walletAccess.merchantId(authentication), request);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('MERCHANT','ADMIN','FINANCE_AGENT')")
    @Operation(summary = "Lister les retraits", description = "Tous pour le financier, les siens pour un marchand.")
    public List<PayoutResponseDTO> list(@RequestParam(required = false) PayoutStatus status,
                                        Authentication authentication) {
        return payoutService.list(
                walletAccess.isStaff(authentication) ? null : walletAccess.merchantId(authentication), status);
    }

    @PutMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_AGENT')")
    @Operation(summary = "Approuver un virement")
    public PayoutResponseDTO approve(@PathVariable Long id, @Valid @RequestBody(required = false) PayoutDecisionDTO body) {
        return payoutService.decide(id, PayoutStatus.APPROVED, body == null ? null : body.note());
    }

    @PutMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_AGENT')")
    @Operation(summary = "Rejeter un virement", description = "Le montant réservé revient dans le solde du marchand.")
    public PayoutResponseDTO reject(@PathVariable Long id, @Valid @RequestBody(required = false) PayoutDecisionDTO body) {
        return payoutService.decide(id, PayoutStatus.REJECTED, body == null ? null : body.note());
    }
}
