package tn.esprit.autoloc.transactionservice.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.esprit.autoloc.transactionservice.dto.PlatformCommissionResponseDTO;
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

import java.util.List;

@RestController
@RequestMapping("/api/transactions")
public class FinancialTransactionController {

    private final SettlementService settlementService;
    private final WalletService walletService;
    private final PayoutService payoutService;
    private final RefundService refundService;
    private final PlatformCommissionService platformCommissionService;
    private final TrustedDeliverySource trustedDeliverySource;

    public FinancialTransactionController(
            SettlementService settlementService,
            WalletService walletService,
            PayoutService payoutService,
            RefundService refundService,
            PlatformCommissionService platformCommissionService,
            TrustedDeliverySource trustedDeliverySource) {
        this.settlementService = settlementService;
        this.walletService = walletService;
        this.payoutService = payoutService;
        this.refundService = refundService;
        this.platformCommissionService = platformCommissionService;
        this.trustedDeliverySource = trustedDeliverySource;
    }

    @PostMapping("/settlements")
    public ResponseEntity<SettlementResponseDTO> settle(
            @RequestHeader(value = TrustedDeliverySource.TOKEN_HEADER, required = false) String deliveryToken,
            @Valid @RequestBody SettlementRequestDTO request) {
        trustedDeliverySource.requireTrusted(deliveryToken);
        return ResponseEntity.status(HttpStatus.CREATED).body(settlementService.processSettlement(request));
    }

    @GetMapping("/merchant/{merchantId}/wallet")
    public WalletResponseDTO merchantWallet(@PathVariable Long merchantId) {
        return walletService.getMerchantWallet(merchantId);
    }

    @GetMapping("/merchant/{merchantId}/history")
    public List<TransactionHistoryResponseDTO> merchantHistory(@PathVariable Long merchantId) {
        return walletService.getMerchantHistory(merchantId);
    }

    @PostMapping("/merchant/{merchantId}/payout")
    public ResponseEntity<PayoutResponseDTO> payout(
            @PathVariable Long merchantId,
            @Valid @RequestBody PayoutRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(payoutService.requestPayout(merchantId, request));
    }

    @GetMapping("/merchant/{merchantId}/payouts")
    public List<PayoutResponseDTO> merchantPayouts(@PathVariable Long merchantId) {
        return payoutService.getMerchantPayouts(merchantId);
    }

    @GetMapping("/supplier/{supplierId}/wallet")
    public WalletResponseDTO supplierWallet(@PathVariable Long supplierId) {
        return walletService.getSupplierWallet(supplierId);
    }

    @GetMapping("/supplier/{supplierId}/history")
    public List<TransactionHistoryResponseDTO> supplierHistory(@PathVariable Long supplierId) {
        return walletService.getSupplierHistory(supplierId);
    }

    @GetMapping("/platform/commissions")
    public PlatformCommissionResponseDTO platformCommissions() {
        return platformCommissionService.getTotalCommissions();
    }

    @PostMapping("/refunds")
    public ResponseEntity<TransactionHistoryResponseDTO> refund(@Valid @RequestBody RefundRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(refundService.refundOrder(request));
    }
}
