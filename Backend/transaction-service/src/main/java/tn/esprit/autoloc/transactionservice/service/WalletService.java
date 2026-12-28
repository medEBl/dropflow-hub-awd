package tn.esprit.autoloc.transactionservice.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.autoloc.transactionservice.dto.TransactionHistoryResponseDTO;
import tn.esprit.autoloc.transactionservice.dto.WalletResponseDTO;
import tn.esprit.autoloc.transactionservice.entity.MerchantWallet;
import tn.esprit.autoloc.transactionservice.entity.PayoutMovement;
import tn.esprit.autoloc.transactionservice.entity.SupplierWallet;
import tn.esprit.autoloc.transactionservice.entity.TransactionHistory;
import tn.esprit.autoloc.transactionservice.enums.TransactionType;
import tn.esprit.autoloc.transactionservice.enums.PayoutMovementType;
import tn.esprit.autoloc.transactionservice.enums.WalletType;
import tn.esprit.autoloc.transactionservice.exception.WalletNotFoundException;
import tn.esprit.autoloc.transactionservice.repository.MerchantWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.PayoutMovementRepository;
import tn.esprit.autoloc.transactionservice.repository.SupplierWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.TransactionHistoryRepository;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class WalletService {

    private final SupplierWalletRepository supplierWalletRepository;
    private final MerchantWalletRepository merchantWalletRepository;
    private final TransactionHistoryRepository transactionHistoryRepository;
    private final PayoutMovementRepository payoutMovementRepository;

    public WalletService(
            SupplierWalletRepository supplierWalletRepository,
            MerchantWalletRepository merchantWalletRepository,
            TransactionHistoryRepository transactionHistoryRepository,
            PayoutMovementRepository payoutMovementRepository) {
        this.supplierWalletRepository = supplierWalletRepository;
        this.merchantWalletRepository = merchantWalletRepository;
        this.transactionHistoryRepository = transactionHistoryRepository;
        this.payoutMovementRepository = payoutMovementRepository;
    }

    @Transactional(readOnly = true)
    public WalletResponseDTO getSupplierWallet(String supplierId) {
        SupplierWallet wallet = supplierWalletRepository.findBySupplierId(supplierId)
                .orElseThrow(() -> new WalletNotFoundException("Supplier wallet not found"));
        return new WalletResponseDTO(wallet.getSupplierId(), WalletType.SUPPLIER.name(),
                wallet.getTotalEarnings(), wallet.getAvailableBalance());
    }

    @Transactional(readOnly = true)
    public WalletResponseDTO getMerchantWallet(String merchantId) {
        MerchantWallet wallet = merchantWalletRepository.findByMerchantId(merchantId)
                .orElseThrow(() -> new WalletNotFoundException("Merchant wallet not found"));
        return new WalletResponseDTO(wallet.getMerchantId(), WalletType.MERCHANT.name(),
                wallet.getTotalEarnings(), wallet.getAvailableBalance());
    }

    /** For the financial staff, who know the id but not always the kind of owner. */
    @Transactional(readOnly = true)
    public WalletResponseDTO getWallet(String ownerId) {
        return merchantWalletRepository.existsByMerchantId(ownerId)
                ? getMerchantWallet(ownerId) : getSupplierWallet(ownerId);
    }

    @Transactional(readOnly = true)
    public List<TransactionHistoryResponseDTO> getSupplierHistory(String supplierId) {
        return transactionHistoryRepository.findBySupplierIdOrderByCreatedAtDesc(supplierId)
                .stream()
                .filter(transaction -> transaction.getTransactionType() == TransactionType.SUPPLIER_EARNING)
                .map(this::fromHistory).toList();
    }

    @Transactional(readOnly = true)
    public List<TransactionHistoryResponseDTO> getMerchantHistory(String merchantId) {
        List<TransactionHistoryResponseDTO> history = new ArrayList<>(
                transactionHistoryRepository.findByMerchantIdOrderByCreatedAtDesc(merchantId)
                        .stream()
                        // The supplier and platform shares of the same order are not the merchant's money
                        .filter(line -> line.getTransactionType() == TransactionType.MERCHANT_EARNING
                                || line.getTransactionType() == TransactionType.REFUND)
                        .map(this::fromHistory).toList());
        for (PayoutMovement movement : payoutMovementRepository.findByMerchantIdOrderByCreatedAtDesc(merchantId)) {
            history.add(fromPayoutMovement(movement));
        }
        history.sort(Comparator.comparing(TransactionHistoryResponseDTO::getCreatedAt).reversed());
        return history;
    }

    private TransactionHistoryResponseDTO fromPayoutMovement(PayoutMovement movement) {
        TransactionHistoryResponseDTO response = new TransactionHistoryResponseDTO();
        response.setPayoutId(movement.getPayoutId());
        response.setMerchantId(movement.getMerchantId());
        response.setTransactionType(TransactionType.PAYOUT);
        response.setAmount(movement.getBalanceChange());
        response.setDescription(switch (movement.getMovementType()) {
            case RESERVATION -> "Payout reservation of " + movement.getPayoutAmount();
            case PAID -> "External payout confirmed for " + movement.getPayoutAmount();
            case REJECTED -> "Payout rejected; reservation released";
            case CANCELLED -> "Payout cancelled; reservation released";
        });
        response.setStatus(movement.getMovementType().name());
        response.setCreatedAt(movement.getCreatedAt());
        return response;
    }

    private TransactionHistoryResponseDTO fromHistory(TransactionHistory transaction) {
        TransactionHistoryResponseDTO response = new TransactionHistoryResponseDTO();
        response.setOrderId(transaction.getOrderId());
        response.setSupplierId(transaction.getSupplierId());
        response.setMerchantId(transaction.getMerchantId());
        response.setTransactionType(transaction.getTransactionType());
        response.setAmount(transaction.getAmount());
        response.setDescription(transaction.getDescription());
        response.setStatus(transaction.getStatus().name());
        response.setCreatedAt(transaction.getCreatedAt());
        return response;
    }
}
