package tn.esprit.autoloc.transactionservice.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.autoloc.transactionservice.dto.RefundRequestDTO;
import tn.esprit.autoloc.transactionservice.dto.TransactionHistoryResponseDTO;
import tn.esprit.autoloc.transactionservice.entity.MerchantWallet;
import tn.esprit.autoloc.transactionservice.entity.OrderSettlement;
import tn.esprit.autoloc.transactionservice.entity.TransactionHistory;
import tn.esprit.autoloc.transactionservice.enums.SettlementStatus;
import tn.esprit.autoloc.transactionservice.enums.TransactionHistoryStatus;
import tn.esprit.autoloc.transactionservice.enums.TransactionType;
import tn.esprit.autoloc.transactionservice.exception.InsufficientBalanceException;
import tn.esprit.autoloc.transactionservice.exception.InvalidFinancialAmountException;
import tn.esprit.autoloc.transactionservice.exception.RefundAlreadyProcessedException;
import tn.esprit.autoloc.transactionservice.exception.WalletNotFoundException;
import tn.esprit.autoloc.transactionservice.repository.MerchantWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.OrderSettlementRepository;
import tn.esprit.autoloc.transactionservice.repository.TransactionHistoryRepository;

@Service
public class RefundService {

    private final OrderSettlementRepository settlementRepository;
    private final MerchantWalletRepository merchantWalletRepository;
    private final TransactionHistoryRepository transactionHistoryRepository;

    public RefundService(
            OrderSettlementRepository settlementRepository,
            MerchantWalletRepository merchantWalletRepository,
            TransactionHistoryRepository transactionHistoryRepository) {
        this.settlementRepository = settlementRepository;
        this.merchantWalletRepository = merchantWalletRepository;
        this.transactionHistoryRepository = transactionHistoryRepository;
    }

    @Transactional
    public TransactionHistoryResponseDTO refundOrder(RefundRequestDTO request) {
        if (request == null || request.getOrderId() == null || request.getOrderId() <= 0) {
            throw new InvalidFinancialAmountException("A positive orderId is required");
        }
        OrderSettlement settlement = settlementRepository.findLockedByOrderId(request.getOrderId())
                .orElseThrow(() -> new IllegalArgumentException("Settlement for order was not found"));
        if (settlement.getStatus() == SettlementStatus.REVERSED
                || transactionHistoryRepository.existsByOrderIdAndTransactionType(
                        request.getOrderId(), TransactionType.REFUND)) {
            throw new RefundAlreadyProcessedException("Order " + request.getOrderId() + " has already been refunded");
        }
        if (settlement.getStatus() != SettlementStatus.PROCESSED) {
            throw new IllegalArgumentException("Only processed settlements can be refunded");
        }

        MerchantWallet wallet = merchantWalletRepository.findByMerchantIdForUpdate(settlement.getMerchantId())
                .orElseThrow(() -> new WalletNotFoundException("Merchant wallet not found"));
        if (wallet.getAvailableBalance().compareTo(settlement.getMerchantEarning()) < 0) {
            throw new InsufficientBalanceException("Merchant no longer has the settled earning available to refund");
        }
        wallet.setAvailableBalance(wallet.getAvailableBalance().subtract(settlement.getMerchantEarning()));
        merchantWalletRepository.save(wallet);

        settlement.setStatus(SettlementStatus.REVERSED);
        settlementRepository.save(settlement);

        String description = request.getDescription() == null || request.getDescription().isBlank()
                ? "Merchant earning reversed for order refund"
                : request.getDescription();
        TransactionHistory refund = transactionHistoryRepository.save(new TransactionHistory(
                settlement.getOrderId(),
                settlement.getSupplierId(),
                settlement.getMerchantId(),
                TransactionType.REFUND,
                settlement.getMerchantEarning().negate(),
                description,
                TransactionHistoryStatus.COMPLETED
        ));

        TransactionHistoryResponseDTO response = new TransactionHistoryResponseDTO();
        response.setOrderId(refund.getOrderId());
        response.setSupplierId(refund.getSupplierId());
        response.setMerchantId(refund.getMerchantId());
        response.setTransactionType(refund.getTransactionType());
        response.setAmount(refund.getAmount());
        response.setDescription(refund.getDescription());
        response.setStatus(refund.getStatus().name());
        response.setCreatedAt(refund.getCreatedAt());
        return response;
    }
}
