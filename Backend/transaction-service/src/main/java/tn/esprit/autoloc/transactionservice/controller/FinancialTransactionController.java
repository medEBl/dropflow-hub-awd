package tn.esprit.autoloc.transactionservice.controller;

import org.springframework.web.bind.annotation.RequestParam;
import tn.esprit.autoloc.transactionservice.dto.CommissionRuleDTO;
import tn.esprit.autoloc.transactionservice.dto.FinancialReportDTO;
import tn.esprit.autoloc.transactionservice.service.CommissionService;
import java.time.LocalDate;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tn.esprit.autoloc.transactionservice.dto.PlatformCommissionResponseDTO;
import tn.esprit.autoloc.transactionservice.dto.ApiErrorResponse;
import tn.esprit.autoloc.transactionservice.dto.PayoutRequestDTO;
import tn.esprit.autoloc.transactionservice.dto.PayoutResponseDTO;
import tn.esprit.autoloc.transactionservice.dto.PayoutStatusUpdateDTO;
import tn.esprit.autoloc.transactionservice.dto.RefundRequestDTO;
import tn.esprit.autoloc.transactionservice.dto.SettlementRequestDTO;
import tn.esprit.autoloc.transactionservice.dto.SettlementResponseDTO;
import tn.esprit.autoloc.transactionservice.dto.TransactionHistoryResponseDTO;
import tn.esprit.autoloc.transactionservice.dto.WalletResponseDTO;
import tn.esprit.autoloc.transactionservice.service.PlatformCommissionService;
import tn.esprit.autoloc.transactionservice.service.PayoutService;
import tn.esprit.autoloc.transactionservice.service.RefundService;
import tn.esprit.autoloc.transactionservice.service.SettlementService;
import tn.esprit.autoloc.transactionservice.service.WalletService;
import tn.esprit.autoloc.transactionservice.service.TrustedDeliverySource;
import tn.esprit.autoloc.transactionservice.security.WalletAccess;

import java.util.List;

@RestController
@RequestMapping("/api/transactions")
@Tag(name = "Transactions financières", description = "Wallets, historiques, payouts, remboursements et commissions.")
public class FinancialTransactionController {

    private final SettlementService settlementService;
    private final WalletService walletService;
    private final PayoutService payoutService;
    private final RefundService refundService;
    private final PlatformCommissionService platformCommissionService;
    private final TrustedDeliverySource trustedDeliverySource;
    private final WalletAccess walletAccess;
    private final CommissionService commissionService;

    public FinancialTransactionController(
            SettlementService settlementService,
            WalletService walletService,
            PayoutService payoutService,
            RefundService refundService,
            PlatformCommissionService platformCommissionService,
            TrustedDeliverySource trustedDeliverySource,
            WalletAccess walletAccess,
            CommissionService commissionService) {
        this.settlementService = settlementService;
        this.walletService = walletService;
        this.payoutService = payoutService;
        this.refundService = refundService;
        this.platformCommissionService = platformCommissionService;
        this.trustedDeliverySource = trustedDeliverySource;
        this.walletAccess = walletAccess;
        this.commissionService = commissionService;
    }

    @PostMapping("/settlements")
    @Operation(
            summary = "Régler une commande livrée",
            description = "Interne : exige X-Dropflow-Delivery-Token correspondant au secret de livraison configuré. "
                    + "Ne pas appeler avec un simple jeton utilisateur Keycloak."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Settlement traité"),
            @ApiResponse(responseCode = "400", description = "Requête invalide", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Secret de livraison absent ou invalide", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "Settlement déjà traité ou conflit financier", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<SettlementResponseDTO> settle(
            @Parameter(description = "Secret de livraison de confiance, distinct du jeton utilisateur.")
            @RequestHeader(value = TrustedDeliverySource.TOKEN_HEADER, required = false) String deliveryToken,
            @Valid @RequestBody SettlementRequestDTO request) {
        trustedDeliverySource.requireTrusted(deliveryToken);
        return ResponseEntity.status(HttpStatus.CREATED).body(settlementService.processSettlement(request));
    }

    @GetMapping("/merchant/{merchantId}/wallet")
    @PreAuthorize("hasAnyRole('MERCHANT','ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Consulter le wallet marchand", description = "Retourne les gains totaux et le solde disponible du marchand.")
    public WalletResponseDTO merchantWallet(@Parameter(description = "Identifiant du marchand") @PathVariable String merchantId) {
        requireMerchantOwner(merchantId);
        return walletService.getMerchantWallet(merchantId);
    }

    @GetMapping("/merchant/{merchantId}/history")
    @PreAuthorize("hasAnyRole('MERCHANT','ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Consulter l'historique marchand")
    public List<TransactionHistoryResponseDTO> merchantHistory(@Parameter(description = "Identifiant du marchand") @PathVariable String merchantId) {
        requireMerchantOwner(merchantId);
        return walletService.getMerchantHistory(merchantId);
    }

    @PostMapping("/merchant/{merchantId}/payout")
    @PreAuthorize("hasRole('MERCHANT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Demander un payout marchand", description = "La requête exige une clé d'idempotence et un montant positif.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Payout créé", content = @Content(schema = @Schema(implementation = PayoutResponseDTO.class))),
            @ApiResponse(responseCode = "400", description = "Montant ou requête invalide", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Wallet marchand absent", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "Solde insuffisant ou clé d'idempotence en conflit", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<PayoutResponseDTO> payout(
            @Parameter(description = "Identifiant du marchand") @PathVariable String merchantId,
            @Valid @RequestBody PayoutRequestDTO request) {
        requireMerchantOwner(merchantId);
        return ResponseEntity.status(HttpStatus.CREATED).body(payoutService.requestPayout(merchantId, request));
    }

    @GetMapping("/merchant/{merchantId}/payouts")
    @PreAuthorize("hasAnyRole('MERCHANT','ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Lister les payouts marchands et leurs statuts")
    public List<PayoutResponseDTO> merchantPayouts(@Parameter(description = "Identifiant du marchand") @PathVariable String merchantId) {
        requireMerchantOwner(merchantId);
        return payoutService.getMerchantPayouts(merchantId);
    }

    @GetMapping("/supplier/{supplierId}/wallet")
    @PreAuthorize("hasAnyRole('SUPPLIER','ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Consulter le wallet fournisseur", description = "Retourne les gains totaux et le solde disponible du fournisseur.")
    public WalletResponseDTO supplierWallet(@Parameter(description = "Identifiant du fournisseur") @PathVariable String supplierId) {
        requireSupplierOwner(supplierId);
        return walletService.getSupplierWallet(supplierId);
    }

    @GetMapping("/supplier/{supplierId}/history")
    @PreAuthorize("hasAnyRole('SUPPLIER','ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Consulter l'historique des revenus fournisseur")
    public List<TransactionHistoryResponseDTO> supplierHistory(@Parameter(description = "Identifiant du fournisseur") @PathVariable String supplierId) {
        requireSupplierOwner(supplierId);
        return walletService.getSupplierHistory(supplierId);
    }

    @GetMapping("/platform/commissions")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Consulter le total des commissions plateforme")
    public PlatformCommissionResponseDTO platformCommissions() {
        return platformCommissionService.getTotalCommissions();
    }

    @PostMapping("/refunds")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Rembourser une commande", description = "Applique les règles de remboursement et d'idempotence existantes.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Remboursement traité", content = @Content(schema = @Schema(implementation = TransactionHistoryResponseDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "404", description = "Settlement ou wallet absent", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "Remboursement déjà traité", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<TransactionHistoryResponseDTO> refund(@Valid @RequestBody RefundRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(refundService.refundOrder(request));
    }

    @GetMapping("/platform/report")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Rapport financier", description = "Ventes, commissions et profit net. Mois en cours par défaut.")
    public FinancialReportDTO report(@RequestParam(required = false) LocalDate from,
                                     @RequestParam(required = false) LocalDate to) {
        LocalDate end = to == null ? LocalDate.now() : to;
        return settlementService.report(from == null ? end.withDayOfMonth(1) : from, end);
    }

    @GetMapping("/platform/commission-rules")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Lister les règles de commission")
    public List<CommissionRuleDTO> commissionRules() {
        return commissionService.list();
    }

    @PostMapping("/platform/commission-rules")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Ajouter une règle de commission", description = "S'applique aux livraisons à partir de validFrom.")
    public ResponseEntity<CommissionRuleDTO> addCommissionRule(@Valid @RequestBody CommissionRuleDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(commissionService.create(request));
    }

    @PutMapping("/platform/commission-rules/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Modifier une règle qui n'a pas encore commencé", description = "409 si la règle est déjà appliquée.")
    public CommissionRuleDTO updateCommissionRule(@PathVariable Long id, @Valid @RequestBody CommissionRuleDTO request) {
        return commissionService.update(id, request);
    }

    @DeleteMapping("/platform/commission-rules/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Supprimer une règle qui n'a pas encore commencé", description = "409 si la règle est déjà appliquée.")
    public void deleteCommissionRule(@PathVariable Long id) {
        commissionService.delete(id);
    }

    private void requireMerchantOwner(String merchantId) {
        walletAccess.requireMerchant(SecurityContextHolder.getContext().getAuthentication(), merchantId);
    }

    private void requireSupplierOwner(String supplierId) {
        walletAccess.requireSupplier(SecurityContextHolder.getContext().getAuthentication(), supplierId);
    }
}
