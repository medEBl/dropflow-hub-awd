package tn.esprit.autoloc.transactionservice.service;

import org.springframework.context.ApplicationEventPublisher;
import tn.esprit.autoloc.transactionservice.dto.FinancialReportDTO;
import tn.esprit.autoloc.transactionservice.dto.ProfitCreditedEvent;
import tn.esprit.autoloc.transactionservice.entity.CommissionRule;
import tn.esprit.autoloc.transactionservice.entity.LedgerEntry;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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
    private final CommissionService commissionService;
    private final LedgerService ledgerService;
    private final ApplicationEventPublisher events;
    private final String platformOwnerId;

    public SettlementService(
            SupplierWalletRepository supplierWalletRepository,
            MerchantWalletRepository merchantWalletRepository,
            OrderSettlementRepository settlementRepository,
            TransactionHistoryRepository transactionHistoryRepository,
            TransactionRepository transactionRepository,
            CommissionService commissionService,
            LedgerService ledgerService,
            ApplicationEventPublisher events,
            @Value("${dropflow.finance.platform-owner-id:PLATFORM}") String platformOwnerId) {
        this.supplierWalletRepository = supplierWalletRepository;
        this.merchantWalletRepository = merchantWalletRepository;
        this.settlementRepository = settlementRepository;
        this.transactionHistoryRepository = transactionHistoryRepository;
        this.transactionRepository = transactionRepository;
        this.commissionService = commissionService;
        this.ledgerService = ledgerService;
        this.events = events;
        this.platformOwnerId = platformOwnerId;
    }

    /** Settlement with amounts supplied by a trusted source (X-Dropflow-Delivery-Token). */
    @Transactional
    public SettlementResponseDTO processSettlement(SettlementRequestDTO request) {
        validateRequest(request);
        if (!"DELIVERED".equalsIgnoreCase(request.getOrderStatus().trim())) {
            throw new OrderNotDeliveredException("Only delivered orders can be settled");
        }
        return settle(new SettlementCommand(
                request.getOrderId(),
                request.getMerchantId(),
                List.of(new SettlementCommand.SupplierShare(request.getSupplierId(), request.getSupplierPrice())),
                request.getSellingPrice(),
                LocalDateTime.now()));
    }

    @Transactional
    public SettlementResponseDTO settle(SettlementCommand command) {
        Long orderId = command.orderId();
        String merchantId = requireOwnerId(command.merchantId());
        if (settlementRepository.existsByOrderId(orderId)) {
            throw new OrderAlreadySettledException("Order " + orderId + " is already settled");
        }
        BigDecimal sellingPrice = positiveMoney(command.codCollected());
        // Sorted by supplier: concurrent settlements always lock the wallets in the same order
        List<SettlementCommand.SupplierShare> suppliers = command.suppliers().stream()
                .map(share -> new SettlementCommand.SupplierShare(
                        requireOwnerId(share.supplierId()), positiveMoney(share.amount())))
                .sorted(Comparator.comparing(SettlementCommand.SupplierShare::supplierId))
                .toList();
        BigDecimal supplierEarning = suppliers.stream().map(SettlementCommand.SupplierShare::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        // Null when the order mixes several suppliers: the detail is in the SUPPLIER_EARNING lines
        String singleSupplier = suppliers.size() == 1 ? suppliers.get(0).supplierId() : null;

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime deliveredAt = command.deliveredAt() == null ? now : command.deliveredAt();
        BigDecimal margin = calculateMargin(sellingPrice, supplierEarning);
        CommissionRule rule = commissionService.ruleFor(deliveredAt.toLocalDate());
        BigDecimal commission = CommissionService.commission(rule, margin, sellingPrice);
        BigDecimal merchantEarning = calculateMerchantEarning(margin, commission);

        OrderSettlement settlement = new OrderSettlement();
        settlement.setOrderId(orderId);
        settlement.setSupplierId(singleSupplier);
        settlement.setMerchantId(merchantId);
        settlement.setSupplierPrice(supplierEarning);
        settlement.setSellingPrice(sellingPrice);
        settlement.setMargin(margin);
        settlement.setCommissionRate(
                rule.getRate().multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP));
        settlement.setPlatformCommission(commission);
        settlement.setSupplierEarning(supplierEarning);
        settlement.setMerchantEarning(merchantEarning);
        settlement.setStatus(SettlementStatus.PROCESSED);
        settlement.setDeliveredAt(deliveredAt);
        settlement.setProcessedAt(now);

        try {
            settlementRepository.saveAndFlush(settlement);
        } catch (DataIntegrityViolationException exception) {
            if (isOrderUniquenessViolation(exception)) {
                throw new OrderAlreadySettledException(
                        "Order " + orderId + " is already settled");
            }
            throw exception;
        }

        List<LedgerEntry> ledger = new ArrayList<>();
        ledger.add(LedgerEntry.debit(LedgerService.COD, sellingPrice));

        for (SettlementCommand.SupplierShare share : suppliers) {
            supplierWalletRepository.createIfAbsent(share.supplierId());
            SupplierWallet supplierWallet = supplierWalletRepository
                    .findBySupplierIdForUpdate(share.supplierId())
                    .orElseThrow(() -> new IllegalStateException("Supplier wallet could not be initialized"));
            supplierWallet.setTotalEarnings(supplierWallet.getTotalEarnings().add(share.amount()));
            // The supplier collected this amount directly; availableBalance is deliberately unchanged.
            supplierWalletRepository.save(supplierWallet);
            record(orderId, share.supplierId(), merchantId, share.supplierId(), WalletType.SUPPLIER,
                    TransactionType.SUPPLIER_EARNING, share.amount(),
                    "Supplier collected payment directly on delivery");
            ledger.add(LedgerEntry.credit(LedgerService.supplier(share.supplierId()), share.amount()));
        }

        merchantWalletRepository.createIfAbsent(merchantId);
        MerchantWallet merchantWallet = merchantWalletRepository
                .findByMerchantIdForUpdate(merchantId)
                .orElseThrow(() -> new IllegalStateException("Merchant wallet could not be initialized"));
        merchantWallet.setTotalEarnings(merchantWallet.getTotalEarnings().add(merchantEarning));
        merchantWallet.setAvailableBalance(merchantWallet.getAvailableBalance().add(merchantEarning));
        merchantWalletRepository.save(merchantWallet);

        record(orderId, singleSupplier, merchantId, merchantId, WalletType.MERCHANT,
                TransactionType.MERCHANT_EARNING, merchantEarning, "Merchant earning after platform commission");
        record(orderId, singleSupplier, merchantId, platformOwnerId, WalletType.PLATFORM,
                TransactionType.PLATFORM_COMMISSION, commission, "Platform commission calculated on delivery");
        ledger.add(LedgerEntry.credit(LedgerService.merchant(merchantId), merchantEarning));
        ledger.add(LedgerEntry.credit(LedgerService.PLATFORM, commission));
        ledgerService.post(orderId, null, ledger);

        events.publishEvent(ProfitCreditedEvent.of(
                orderId, merchantId, merchantEarning, merchantWallet.getAvailableBalance()));

        return toResponse(settlement);
    }

    /** One movement, in the readable history and in the owner's transactions. */
    private void record(
            Long orderId,
            String supplierId,
            String merchantId,
            String ownerId,
            WalletType walletType,
            TransactionType transactionType,
            BigDecimal amount,
            String description) {
        transactionHistoryRepository.save(new TransactionHistory(orderId, supplierId, merchantId, transactionType,
                amount, description, TransactionHistoryStatus.COMPLETED));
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

    public BigDecimal calculateMerchantEarning(BigDecimal margin, BigDecimal platformCommission) {
        return money(margin).subtract(money(platformCommission)).setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional(readOnly = true)
    public Optional<SettlementStatus> checkSettlementStatus(Long orderId) {
        return settlementRepository.findByOrderId(orderId).map(OrderSettlement::getStatus);
    }

    @Transactional(readOnly = true)
    public List<SettlementResponseDTO> findByMerchant(String merchantId) {
        return settlementRepository.findByMerchantIdOrderByProcessedAtDesc(merchantId).stream()
                .map(this::toResponse).toList();
    }

    /** Both days included. */
    @Transactional(readOnly = true)
    public FinancialReportDTO report(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new InvalidFinancialAmountException("The start date must not be after the end date");
        }
        return settlementRepository.totals(SettlementStatus.PROCESSED, from.atStartOfDay(), to.plusDays(1).atStartOfDay())
                .toReport(from, to);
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
        if (request.getOrderId() <= 0) {
            throw new InvalidFinancialAmountException("Order ID must be positive");
        }
    }

    private static String requireOwnerId(String ownerId) {
        if (ownerId == null || ownerId.isBlank() || ownerId.length() > 64) {
            throw new InvalidFinancialAmountException("Merchant and supplier identifiers are required (64 characters at most)");
        }
        return ownerId;
    }

    private BigDecimal positiveMoney(BigDecimal amount) {
        BigDecimal rounded = money(amount);
        if (rounded.signum() == 0) {
            throw new InvalidFinancialAmountException("Prices must be positive");
        }
        return rounded;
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
        response.setSettlementId(settlement.getId());
        response.setOrderId(settlement.getOrderId());
        response.setMerchantId(settlement.getMerchantId());
        response.setSupplierId(settlement.getSupplierId());
        response.setDeliveredAt(settlement.getDeliveredAt());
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
