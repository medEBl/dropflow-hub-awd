package tn.esprit.autoloc.transactionservice.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.esprit.autoloc.transactionservice.dto.SettlementRequestDTO;
import tn.esprit.autoloc.transactionservice.dto.SettlementResponseDTO;
import tn.esprit.autoloc.transactionservice.entity.MerchantWallet;
import tn.esprit.autoloc.transactionservice.entity.OrderSettlement;
import tn.esprit.autoloc.transactionservice.entity.SupplierWallet;
import tn.esprit.autoloc.transactionservice.entity.Transaction;
import tn.esprit.autoloc.transactionservice.entity.TransactionHistory;
import tn.esprit.autoloc.transactionservice.enums.SettlementStatus;
import tn.esprit.autoloc.transactionservice.enums.TransactionHistoryStatus;
import tn.esprit.autoloc.transactionservice.enums.TransactionType;
import tn.esprit.autoloc.transactionservice.enums.WalletType;
import tn.esprit.autoloc.transactionservice.exception.InvalidFinancialAmountException;
import tn.esprit.autoloc.transactionservice.exception.OrderAlreadySettledException;
import tn.esprit.autoloc.transactionservice.exception.OrderNotDeliveredException;
import tn.esprit.autoloc.transactionservice.repository.MerchantWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.OrderSettlementRepository;
import tn.esprit.autoloc.transactionservice.repository.SupplierWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.TransactionHistoryRepository;
import tn.esprit.autoloc.transactionservice.repository.TransactionRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;

@Service
public class SettlementService {

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999.99");

    private final SupplierWalletRepository supplierWalletRepository;
    private final MerchantWalletRepository merchantWalletRepository;
    private final OrderSettlementRepository settlementRepository;
    private final TransactionHistoryRepository transactionHistoryRepository;
    private final TransactionRepository transactionRepository;
    private final BigDecimal commissionRate;
    private final Long platformOwnerId;

    public SettlementService(
            SupplierWalletRepository supplierWalletRepository,
            MerchantWalletRepository merchantWalletRepository,
            OrderSettlementRepository settlementRepository,
            TransactionHistoryRepository transactionHistoryRepository,
            TransactionRepository transactionRepository,
            @Value("${dropflow.finance.platform-owner-id:1}") Long platformOwnerId,
            @Value("${dropflow.finance.commission-rate:0.10}") BigDecimal commissionRate) {
        this.supplierWalletRepository = supplierWalletRepository;
        this.merchantWalletRepository = merchantWalletRepository;
        this.settlementRepository = settlementRepository;
        this.transactionHistoryRepository = transactionHistoryRepository;
        this.transactionRepository = transactionRepository;
        if (platformOwnerId == null || platformOwnerId <= 0) {
            throw new IllegalArgumentException("Platform owner ID must be positive");
        }
        this.platformOwnerId = platformOwnerId;
        if (commissionRate.signum() < 0 || commissionRate.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("Commission rate must be between 0 and 1");
        }
        this.commissionRate = commissionRate;
    }

    @Transactional
    public SettlementResponseDTO processSettlement(SettlementRequestDTO request) {
        validateRequest(request);
        if (!"DELIVERED".equalsIgnoreCase(request.getOrderStatus().trim())) {
            throw new OrderNotDeliveredException("Only delivered orders can be settled");
        }

        if (settlementRepository.existsByOrderId(request.getOrderId())) {
            throw new OrderAlreadySettledException("Order " + request.getOrderId() + " is already settled");
        }
        validateFinancialAmounts(request);

        BigDecimal supplierPrice = money(request.getSupplierPrice());
        BigDecimal sellingPrice = money(request.getSellingPrice());
        if (sellingPrice.compareTo(supplierPrice) < 0) {
            throw new InvalidFinancialAmountException(
                    "Selling price must be greater than or equal to supplier price");
        }

        BigDecimal margin = calculateMargin(sellingPrice, supplierPrice);
        BigDecimal commission = calculatePlatformCommission(margin);
        BigDecimal merchantEarning = calculateMerchantEarning(margin, commission);
        BigDecimal supplierEarning = supplierPrice;
        LocalDateTime now = LocalDateTime.now();

        OrderSettlement settlement = new OrderSettlement();
        settlement.setOrderId(request.getOrderId());
        settlement.setSupplierId(request.getSupplierId());
        settlement.setMerchantId(request.getMerchantId());
        settlement.setSupplierPrice(supplierPrice);
        settlement.setSellingPrice(sellingPrice);
        settlement.setMargin(margin);
        settlement.setCommissionRate(
                commissionRate.multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP));
        settlement.setPlatformCommission(commission);
        settlement.setSupplierEarning(supplierEarning);
        settlement.setMerchantEarning(merchantEarning);
        settlement.setStatus(SettlementStatus.PROCESSED);
        settlement.setDeliveredAt(now);
        settlement.setProcessedAt(now);

        try {
            settlementRepository.saveAndFlush(settlement);
        } catch (DataIntegrityViolationException exception) {
            if (isOrderUniquenessViolation(exception)) {
                throw new OrderAlreadySettledException(
                        "Order " + request.getOrderId() + " is already settled");
            }
            throw exception;
        }

        supplierWalletRepository.createIfAbsent(request.getSupplierId());
        SupplierWallet supplierWallet = supplierWalletRepository
                .findBySupplierIdForUpdate(request.getSupplierId())
                .orElseThrow(() -> new IllegalStateException("Supplier wallet could not be initialized"));
        supplierWallet.setTotalEarnings(supplierWallet.getTotalEarnings().add(supplierEarning));
        // The supplier collected this amount directly; availableBalance is deliberately unchanged.
        supplierWalletRepository.save(supplierWallet);

        merchantWalletRepository.createIfAbsent(request.getMerchantId());
        MerchantWallet merchantWallet = merchantWalletRepository
                .findByMerchantIdForUpdate(request.getMerchantId())
                .orElseThrow(() -> new IllegalStateException("Merchant wallet could not be initialized"));
        merchantWallet.setTotalEarnings(merchantWallet.getTotalEarnings().add(merchantEarning));
        merchantWallet.setAvailableBalance(merchantWallet.getAvailableBalance().add(merchantEarning));
        merchantWalletRepository.save(merchantWallet);

        transactionHistoryRepository.save(new TransactionHistory(
                request.getOrderId(),
                request.getSupplierId(),
                request.getMerchantId(),
                TransactionType.SUPPLIER_EARNING,
                supplierEarning,
                "Supplier collected payment directly on delivery",
                TransactionHistoryStatus.COMPLETED
        ));
        transactionHistoryRepository.save(new TransactionHistory(
                request.getOrderId(),
                request.getSupplierId(),
                request.getMerchantId(),
                TransactionType.MERCHANT_EARNING,
                merchantEarning,
                "Merchant earning after platform commission",
                TransactionHistoryStatus.COMPLETED
        ));
        transactionHistoryRepository.save(new TransactionHistory(
                request.getOrderId(),
                request.getSupplierId(),
                request.getMerchantId(),
                TransactionType.PLATFORM_COMMISSION,
                commission,
                "Platform commission calculated on order margin",
                TransactionHistoryStatus.COMPLETED
        ));

        saveTransaction(request.getOrderId(), request.getSupplierId(), WalletType.SUPPLIER,
                TransactionType.SUPPLIER_EARNING, supplierEarning, "Supplier collected payment directly on delivery");
        saveTransaction(request.getOrderId(), request.getMerchantId(), WalletType.MERCHANT,
                TransactionType.MERCHANT_EARNING, merchantEarning, "Merchant earning after platform commission");
        saveTransaction(request.getOrderId(), platformOwnerId, WalletType.PLATFORM,
                TransactionType.PLATFORM_COMMISSION, commission, "Platform commission calculated on order margin");

        return toResponse(settlement);
    }

    private void saveTransaction(
            Long orderId,
            Long ownerId,
            WalletType walletType,
            TransactionType transactionType,
            BigDecimal amount,
            String description) {
        Transaction transaction = new Transaction();
        transaction.setOrderId(orderId);
        transaction.setOwnerId(ownerId);
        transaction.setWalletType(walletType);
        transaction.setTransactionType(transactionType);
        transaction.setAmount(amount);
        transaction.setDescription(description);
        transactionRepository.save(transaction);
    }

    public BigDecimal calculateMargin(BigDecimal sellingPrice, BigDecimal supplierPrice) {
        BigDecimal margin = money(sellingPrice).subtract(money(supplierPrice));
        if (margin.signum() < 0) {
            throw new InvalidFinancialAmountException(
                    "Selling price must be greater than or equal to supplier price");
        }
        return margin;
    }

    public BigDecimal calculatePlatformCommission(BigDecimal margin) {
        return money(margin).multiply(commissionRate).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal calculateMerchantEarning(BigDecimal margin, BigDecimal platformCommission) {
        return money(margin).subtract(money(platformCommission)).setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional(readOnly = true)
    public Optional<SettlementStatus> checkSettlementStatus(Long orderId) {
        return settlementRepository.findByOrderId(orderId).map(OrderSettlement::getStatus);
    }

    @Transactional(readOnly = true)
    public Optional<SettlementResponseDTO> findSettlement(Long orderId) {
        if (orderId == null || orderId <= 0) {
            throw new InvalidFinancialAmountException("Order ID must be positive");
        }
        return settlementRepository.findByOrderId(orderId).map(this::toResponse);
    }

    private void validateRequest(SettlementRequestDTO request) {
        if (request == null
                || request.getOrderId() == null
                || request.getSupplierId() == null
                || request.getMerchantId() == null
                || request.getOrderStatus() == null) {
            throw new InvalidFinancialAmountException("Order identifiers and status are required");
        }
        if (request.getOrderId() <= 0 || request.getSupplierId() <= 0 || request.getMerchantId() <= 0) {
            throw new InvalidFinancialAmountException("Identifiers must be positive");
        }
    }

    private void validateFinancialAmounts(SettlementRequestDTO request) {
        if (request.getSupplierPrice() == null || request.getSellingPrice() == null) {
            throw new InvalidFinancialAmountException("Supplier and selling prices are required");
        }
        validateAmount(request.getSupplierPrice());
        validateAmount(request.getSellingPrice());
        if (request.getSupplierPrice().signum() <= 0 || request.getSellingPrice().signum() <= 0) {
            throw new InvalidFinancialAmountException("Prices must be positive");
        }
    }

    private BigDecimal money(BigDecimal amount) {
        validateAmount(amount);
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    private void validateAmount(BigDecimal amount) {
        if (amount == null || amount.signum() < 0 || amount.compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidFinancialAmountException("Amount is outside the supported monetary range");
        }
    }

    private boolean isOrderUniquenessViolation(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                String constraintName = violation.getConstraintName();
                if (constraintName != null) {
                    return constraintName.equalsIgnoreCase("uk_settlement_order")
                            || constraintName.toLowerCase().contains("order_id");
                }
                SQLException sqlException = violation.getSQLException();
                return sqlException != null
                        && "23505".equals(sqlException.getSQLState())
                        && sqlException.getMessage() != null
                        && sqlException.getMessage().toLowerCase(Locale.ROOT).contains("uk_settlement_order");
            }
            cause = cause.getCause();
        }
        return false;
    }

    private SettlementResponseDTO toResponse(OrderSettlement settlement) {
        SettlementResponseDTO response = new SettlementResponseDTO();
        response.setOrderId(settlement.getOrderId());
        response.setSupplierPrice(settlement.getSupplierPrice());
        response.setSellingPrice(settlement.getSellingPrice());
        response.setMargin(settlement.getMargin());
        response.setCommissionRate(settlement.getCommissionRate());
        response.setPlatformCommission(settlement.getPlatformCommission());
        response.setSupplierEarning(settlement.getSupplierEarning());
        response.setMerchantEarning(settlement.getMerchantEarning());
        response.setStatus(settlement.getStatus());
        return response;
    }
}
