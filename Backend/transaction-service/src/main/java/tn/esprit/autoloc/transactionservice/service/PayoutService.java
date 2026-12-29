package tn.esprit.autoloc.transactionservice.service;

import tn.esprit.autoloc.transactionservice.entity.LedgerEntry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.autoloc.transactionservice.dto.PayoutRequestDTO;
import tn.esprit.autoloc.transactionservice.dto.PayoutResponseDTO;
import tn.esprit.autoloc.transactionservice.dto.PayoutStatusUpdateDTO;
import tn.esprit.autoloc.transactionservice.dto.PayoutUpdateDTO;
import tn.esprit.autoloc.transactionservice.entity.MerchantWallet;
import tn.esprit.autoloc.transactionservice.entity.Payout;
import tn.esprit.autoloc.transactionservice.entity.PayoutMovement;
import tn.esprit.autoloc.transactionservice.enums.PayoutStatus;
import tn.esprit.autoloc.transactionservice.enums.PayoutMovementType;
import tn.esprit.autoloc.transactionservice.enums.WalletType;
import tn.esprit.autoloc.transactionservice.exception.InsufficientBalanceException;
import tn.esprit.autoloc.transactionservice.exception.InvalidPayoutStatusTransitionException;
import tn.esprit.autoloc.transactionservice.exception.InvalidFinancialAmountException;
import tn.esprit.autoloc.transactionservice.exception.ResourceNotFoundException;
import tn.esprit.autoloc.transactionservice.exception.WalletNotFoundException;
import tn.esprit.autoloc.transactionservice.repository.MerchantWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.PayoutRepository;
import tn.esprit.autoloc.transactionservice.repository.PayoutMovementRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;

@Service
public class PayoutService {

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999.99");

    private final MerchantWalletRepository merchantWalletRepository;
    private final PayoutRepository payoutRepository;
    private final PayoutMovementRepository payoutMovementRepository;
    private final LedgerService ledgerService;

    public PayoutService(
            MerchantWalletRepository merchantWalletRepository,
            PayoutRepository payoutRepository,
            PayoutMovementRepository payoutMovementRepository,
            LedgerService ledgerService) {
        this.merchantWalletRepository = merchantWalletRepository;
        this.payoutRepository = payoutRepository;
        this.payoutMovementRepository = payoutMovementRepository;
        this.ledgerService = ledgerService;
    }

    @Transactional
    public PayoutResponseDTO requestPayout(String merchantId, PayoutRequestDTO request) {
        if (merchantId == null || merchantId.isBlank() || request == null
                || request.getAmount() == null || request.getIdempotencyKey() == null
                || request.getIdempotencyKey().isBlank()) {
            throw new InvalidFinancialAmountException("Merchant, amount and idempotency key are required");
        }
        if (request.getAmount().signum() <= 0 || request.getAmount().compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidFinancialAmountException("Payout amount is outside the supported monetary range");
        }
        BigDecimal amount = request.getAmount().setScale(2, RoundingMode.HALF_UP);
        if (amount.signum() <= 0) {
            throw new InvalidFinancialAmountException("Payout amount must be positive");
        }

        var existing = payoutRepository.findByIdempotencyKey(request.getIdempotencyKey());
        if (existing.isPresent()) {
            return existingResponse(existing.get(), merchantId, amount);
        }

        MerchantWallet wallet = merchantWalletRepository.findByMerchantIdForUpdate(merchantId)
                .orElseThrow(() -> new WalletNotFoundException("Merchant wallet not found"));
        // Recheck after acquiring the wallet lock so concurrent requests using the same key are idempotent.
        existing = payoutRepository.findByIdempotencyKey(request.getIdempotencyKey());
        if (existing.isPresent()) {
            return existingResponse(existing.get(), merchantId, amount);
        }
        if (wallet.getAvailableBalance().compareTo(amount) < 0) {
            throw new InsufficientBalanceException("Payout amount exceeds available balance");
        }

        wallet.setAvailableBalance(wallet.getAvailableBalance().subtract(amount));
        merchantWalletRepository.save(wallet);

        Payout payout = new Payout();
        payout.setOwnerId(merchantId);
        payout.setWalletType(WalletType.MERCHANT);
        payout.setAmount(amount);
        payout.setPaymentMethod(request.getPaymentMethod());
        payout.setPaymentDetails(request.getPaymentDetails());
        payout.setIdempotencyKey(request.getIdempotencyKey());
        payout.setStatus(PayoutStatus.REQUESTED);
        Payout savedPayout = payoutRepository.saveAndFlush(payout);
        recordMovement(savedPayout, PayoutMovementType.RESERVATION, amount.negate());
        return toResponse(savedPayout);
    }

    @Transactional(readOnly = true)
    public List<PayoutResponseDTO> getMerchantPayouts(String merchantId) {
        if (merchantId == null || merchantId.isBlank()) {
            throw new InvalidFinancialAmountException("Merchant ID is required");
        }
        return payoutRepository.findByOwnerIdAndWalletTypeOrderByRequestedAtDesc(
                        merchantId, WalletType.MERCHANT)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    /** merchantId null = every merchant, status null = every status. */
    @Transactional(readOnly = true)
    public List<PayoutResponseDTO> list(String merchantId, PayoutStatus status) {
        return payoutRepository.search(WalletType.MERCHANT, merchantId, status).stream().map(this::toResponse).toList();
    }

    /** merchantId null = staff, no limit. */
    @Transactional(readOnly = true)
    public PayoutResponseDTO get(Long payoutId, String merchantId) {
        return toResponse(visible(payoutRepository.findById(payoutId), merchantId));
    }

    /** Only the receiving account can be corrected, and only before a decision: the amount is already reserved. */
    @Transactional
    public PayoutResponseDTO updateAccount(Long payoutId, String merchantId, PayoutUpdateDTO request) {
        Payout payout = visible(payoutRepository.findByIdForUpdate(payoutId), merchantId);
        requireUndecided(payout);
        payout.setPaymentMethod(request.paymentMethod().trim());
        payout.setPaymentDetails(request.paymentDetails().trim());
        return toResponse(payoutRepository.save(payout));
    }

    /** The money goes back to the balance. The payout is kept as CANCELLED: a financial record is never erased. */
    @Transactional
    public void cancel(Long payoutId, String merchantId) {
        requireUndecided(visible(payoutRepository.findByIdForUpdate(payoutId), merchantId));
        decide(payoutId, PayoutStatus.CANCELLED, null);
    }

    /** Someone else's payout is answered 404, as if it did not exist. */
    private static Payout visible(Optional<Payout> payout, String merchantId) {
        return payout.filter(found -> merchantId == null || merchantId.equals(found.getOwnerId()))
                .orElseThrow(() -> new ResourceNotFoundException("Payout not found"));
    }

    private static void requireUndecided(Payout payout) {
        if (payout.getStatus() != PayoutStatus.REQUESTED) {
            throw new InvalidPayoutStatusTransitionException("Payout is already " + payout.getStatus());
        }
    }

    @Transactional
    public PayoutResponseDTO decide(Long payoutId, PayoutStatus decision, String note) {
        PayoutStatusUpdateDTO update = new PayoutStatusUpdateDTO();
        update.setStatus(decision);
        update.setAdminNote(note);
        return updatePayoutStatus(payoutId, update);
    }

    @Transactional
    public PayoutResponseDTO updatePayoutStatus(Long payoutId, PayoutStatusUpdateDTO request) {
        if (payoutId == null || payoutId <= 0 || request == null || request.getStatus() == null) {
            throw new InvalidPayoutStatusTransitionException("Payout ID and target status are required");
        }
        Payout payout = payoutRepository.findByIdForUpdate(payoutId)
                .orElseThrow(() -> new WalletNotFoundException("Payout not found"));
        PayoutStatus currentStatus = payout.getStatus();
        PayoutStatus targetStatus = request.getStatus();
        if (targetStatus == PayoutStatus.PAID) {
            throw new InvalidPayoutStatusTransitionException(
                    "Payout can only be marked paid after a trusted external payment confirmation");
        }
        if (currentStatus == targetStatus) {   // already decided: 409 (m5.md), nothing moves twice
            throw new InvalidPayoutStatusTransitionException("Payout is already " + currentStatus);
        }

        boolean reserved = currentStatus == PayoutStatus.REQUESTED || currentStatus == PayoutStatus.APPROVED;
        boolean allowed = switch (currentStatus) {
            case REQUESTED -> targetStatus == PayoutStatus.APPROVED
                    || targetStatus == PayoutStatus.REJECTED
                    || targetStatus == PayoutStatus.CANCELLED;
            case APPROVED -> targetStatus == PayoutStatus.PAID
                    || targetStatus == PayoutStatus.REJECTED
                    || targetStatus == PayoutStatus.CANCELLED;
            case REJECTED, PAID, CANCELLED -> false;
        };
        if (!allowed) {
            throw new InvalidPayoutStatusTransitionException(
                    "Payout cannot transition from " + currentStatus + " to " + targetStatus);
        }

        boolean releasesReservation = reserved
                && (targetStatus == PayoutStatus.REJECTED || targetStatus == PayoutStatus.CANCELLED);
        if (releasesReservation) {
            MerchantWallet wallet = merchantWalletRepository.findByMerchantIdForUpdate(payout.getOwnerId())
                    .orElseThrow(() -> new WalletNotFoundException("Merchant wallet not found"));
            wallet.setAvailableBalance(wallet.getAvailableBalance().add(payout.getAmount()));
            merchantWalletRepository.save(wallet);
            recordMovement(
                    payout,
                    targetStatus == PayoutStatus.REJECTED
                            ? PayoutMovementType.REJECTED
                            : PayoutMovementType.CANCELLED,
                    payout.getAmount());
        }

        String merchantAccount = LedgerService.merchant(payout.getOwnerId());
        if (targetStatus == PayoutStatus.APPROVED) {
            ledgerService.post(null, payoutId, List.of(
                    LedgerEntry.debit(merchantAccount, payout.getAmount()),
                    LedgerEntry.credit(LedgerService.BANK, payout.getAmount())));
        } else if (currentStatus == PayoutStatus.APPROVED) {
            ledgerService.post(null, payoutId, List.of(
                    LedgerEntry.debit(LedgerService.BANK, payout.getAmount()),
                    LedgerEntry.credit(merchantAccount, payout.getAmount())));
        }

        payout.setStatus(targetStatus);
        payout.setAdminNote(request.getAdminNote());
        if (targetStatus == PayoutStatus.PAID
                || targetStatus == PayoutStatus.REJECTED
                || targetStatus == PayoutStatus.CANCELLED) {
            payout.setProcessedAt(java.time.LocalDateTime.now());
        }
        return toResponse(payoutRepository.save(payout));
    }

    private void recordMovement(Payout payout, PayoutMovementType movementType, BigDecimal balanceChange) {
        payoutMovementRepository.save(new PayoutMovement(
                payout.getId(),
                payout.getOwnerId(),
                movementType,
                payout.getAmount(),
                balanceChange
        ));
    }

    private PayoutResponseDTO existingResponse(Payout payout, String merchantId, BigDecimal amount) {
        if (!payout.getOwnerId().equals(merchantId) || payout.getAmount().compareTo(amount) != 0) {
            throw new InvalidFinancialAmountException(
                    "Idempotency key has already been used for a different payout");
        }
        return toResponse(payout);
    }

    private PayoutResponseDTO toResponse(Payout payout) {
        PayoutResponseDTO response = new PayoutResponseDTO();
        response.setId(payout.getId());
        response.setMerchantId(payout.getOwnerId());
        response.setAmount(payout.getAmount());
        response.setStatus(payout.getStatus());
        response.setPaymentMethod(payout.getPaymentMethod());
        response.setPaymentDetails(payout.getPaymentDetails());
        response.setNote(payout.getAdminNote());
        response.setIdempotencyKey(payout.getIdempotencyKey());
        response.setRequestedAt(payout.getRequestedAt());
        response.setProcessedAt(payout.getProcessedAt());
        return response;
    }
}
