package tn.esprit.autoloc.transactionservice.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import tn.esprit.autoloc.transactionservice.repository.CommissionRuleRepository;
import tn.esprit.autoloc.transactionservice.repository.LedgerEntryRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataIntegrityViolationException;
import org.hibernate.exception.ConstraintViolationException;
import tn.esprit.autoloc.transactionservice.dto.SettlementRequestDTO;
import tn.esprit.autoloc.transactionservice.dto.SettlementResponseDTO;
import tn.esprit.autoloc.transactionservice.entity.MerchantWallet;
import tn.esprit.autoloc.transactionservice.entity.OrderSettlement;
import tn.esprit.autoloc.transactionservice.entity.SupplierWallet;
import tn.esprit.autoloc.transactionservice.entity.TransactionHistory;
import tn.esprit.autoloc.transactionservice.entity.Transaction;
import tn.esprit.autoloc.transactionservice.enums.TransactionType;
import tn.esprit.autoloc.transactionservice.exception.OrderAlreadySettledException;
import tn.esprit.autoloc.transactionservice.exception.InvalidFinancialAmountException;
import tn.esprit.autoloc.transactionservice.exception.OrderNotDeliveredException;
import tn.esprit.autoloc.transactionservice.repository.MerchantWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.OrderSettlementRepository;
import tn.esprit.autoloc.transactionservice.repository.SupplierWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.TransactionHistoryRepository;
import tn.esprit.autoloc.transactionservice.repository.TransactionRepository;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SettlementServiceTest {

    @Mock private SupplierWalletRepository supplierWalletRepository;
    @Mock private MerchantWalletRepository merchantWalletRepository;
    @Mock private OrderSettlementRepository settlementRepository;
    @Mock private TransactionHistoryRepository transactionHistoryRepository;
    @Mock private TransactionRepository transactionRepository;

    @Mock private CommissionRuleRepository commissionRuleRepository;
    @Mock private LedgerEntryRepository ledgerEntryRepository;
    @Mock private ApplicationEventPublisher events;

    private SettlementService service;

    @BeforeEach
    void setUp() {
        service = new SettlementService(
                supplierWalletRepository,
                merchantWalletRepository,
                settlementRepository,
                transactionHistoryRepository,
                transactionRepository,
                new CommissionService(commissionRuleRepository, new BigDecimal("0.10")),
                new LedgerService(ledgerEntryRepository),
                events,
                "PLATFORM");
    }

    @Test
    void settles20And35WithSupplierPaidDirectlyMerchantCredited1350AndCommission150() {
        SupplierWallet supplierWallet = new SupplierWallet();
        supplierWallet.setSupplierId("sup_10");
        MerchantWallet merchantWallet = new MerchantWallet();
        merchantWallet.setMerchantId("mrc_20");
        when(settlementRepository.existsByOrderId(1001L)).thenReturn(false);
        when(settlementRepository.saveAndFlush(any(OrderSettlement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(supplierWalletRepository.findBySupplierIdForUpdate("sup_10")).thenReturn(Optional.of(supplierWallet));
        when(merchantWalletRepository.findByMerchantIdForUpdate("mrc_20")).thenReturn(Optional.of(merchantWallet));
        when(supplierWalletRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(merchantWalletRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(transactionHistoryRepository.save(any(TransactionHistory.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        SettlementResponseDTO response = service.processSettlement(request("DELIVERED"));

        assertEquals(new BigDecimal("15.00"), response.getMargin());
        assertEquals(new BigDecimal("1.50"), response.getPlatformCommission());
        assertEquals(new BigDecimal("20.00"), response.getSupplierEarning());
        assertEquals(new BigDecimal("13.50"), response.getMerchantEarning());
        assertEquals(new BigDecimal("10.00"), response.getCommissionRate());
        assertEquals(new BigDecimal("20.00"), supplierWallet.getTotalEarnings());
        assertEquals(BigDecimal.ZERO, supplierWallet.getAvailableBalance());
        assertEquals(new BigDecimal("13.50"), merchantWallet.getTotalEarnings());
        assertEquals(new BigDecimal("13.50"), merchantWallet.getAvailableBalance());

        ArgumentCaptor<TransactionHistory> captor = ArgumentCaptor.forClass(TransactionHistory.class);
        verify(transactionHistoryRepository, times(3)).save(captor.capture());
        List<TransactionHistory> records = captor.getAllValues();
        assertEquals(List.of(
                TransactionType.SUPPLIER_EARNING,
                TransactionType.MERCHANT_EARNING,
                TransactionType.PLATFORM_COMMISSION
        ), records.stream().map(TransactionHistory::getTransactionType).toList());
        assertEquals(new BigDecimal("20.00"), records.get(0).getAmount());
        assertEquals(new BigDecimal("13.50"), records.get(1).getAmount());
        assertEquals(new BigDecimal("1.50"), records.get(2).getAmount());
        ArgumentCaptor<Transaction> transactions = ArgumentCaptor.forClass(Transaction.class);
        verify(transactionRepository, times(3)).save(transactions.capture());
        assertEquals(List.of(
                new BigDecimal("20.00"),
                new BigDecimal("13.50"),
                new BigDecimal("1.50")
        ), transactions.getAllValues().stream().map(Transaction::getAmount).toList());
    }

    @Test
    void undeliveredOrderCreatesNoFinancialRecords() {
        assertThrows(OrderNotDeliveredException.class, () -> service.processSettlement(request("PROCESSING")));
        verifyNoInteractions(
                supplierWalletRepository, merchantWalletRepository, transactionHistoryRepository, transactionRepository);
        verify(settlementRepository, never()).saveAndFlush(any());
    }

    @Test
    void lowerSellingPriceCreatesNoFinancialRecords() {
        SettlementRequestDTO request = request("DELIVERED");
        request.setSellingPrice(new BigDecimal("19.99"));

        assertThrows(InvalidFinancialAmountException.class, () -> service.processSettlement(request));

        verifyNoInteractions(
                supplierWalletRepository, merchantWalletRepository, transactionHistoryRepository, transactionRepository);
        verify(settlementRepository, never()).saveAndFlush(any());
    }

    @Test
    void duplicateSettlementDoesNotUpdateWallets() {
        when(settlementRepository.existsByOrderId(1001L)).thenReturn(true);
        SettlementRequestDTO duplicate = request("DELIVERED");
        duplicate.setSupplierPrice(null);
        duplicate.setSellingPrice(null);
        assertThrows(OrderAlreadySettledException.class, () -> service.processSettlement(duplicate));
        verifyNoInteractions(
                supplierWalletRepository, merchantWalletRepository, transactionHistoryRepository, transactionRepository);
        verify(settlementRepository, never()).saveAndFlush(any());
    }

    @Test
    void financialWritesAreTransactionalAndPersistenceFailuresPropagate() throws Exception {
        assertTrue(SettlementService.class.getMethod("processSettlement", SettlementRequestDTO.class)
                .isAnnotationPresent(Transactional.class));
        when(settlementRepository.existsByOrderId(1001L)).thenReturn(false);
        when(settlementRepository.saveAndFlush(any(OrderSettlement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(supplierWalletRepository.findBySupplierIdForUpdate("sup_10")).thenReturn(Optional.of(new SupplierWallet()));
        when(supplierWalletRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(transactionHistoryRepository.save(any(TransactionHistory.class)))
                .thenThrow(new IllegalStateException("simulated persistence failure"));

        assertThrows(IllegalStateException.class, () -> service.processSettlement(request("DELIVERED")));
        verify(transactionHistoryRepository).save(any(TransactionHistory.class));
    }

    @Test
    void nonSettlementConstraintFailuresAreNotMisreportedAsDuplicateOrders() {
        when(settlementRepository.existsByOrderId(1001L)).thenReturn(false);
        DataIntegrityViolationException persistenceFailure =
                new DataIntegrityViolationException("unrelated integrity failure");
        when(settlementRepository.saveAndFlush(any(OrderSettlement.class))).thenThrow(persistenceFailure);

        DataIntegrityViolationException thrown = assertThrows(
                DataIntegrityViolationException.class,
                () -> service.processSettlement(request("DELIVERED")));
        assertSame(persistenceFailure, thrown);
        verifyNoInteractions(
                supplierWalletRepository, merchantWalletRepository, transactionHistoryRepository, transactionRepository);
    }

    @Test
    void settlementUniqueConstraintFailureIsReportedAsAnAlreadySettledOrder() {
        when(settlementRepository.existsByOrderId(1001L)).thenReturn(false);
        ConstraintViolationException uniqueViolation = new ConstraintViolationException(
                "duplicate order settlement",
                new SQLException("duplicate key", "23505"),
                "insert into order_settlements",
                "uk_settlement_order");
        when(settlementRepository.saveAndFlush(any(OrderSettlement.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate order", uniqueViolation));

        assertThrows(OrderAlreadySettledException.class,
                () -> service.processSettlement(request("DELIVERED")));
        verifyNoInteractions(supplierWalletRepository, merchantWalletRepository, transactionHistoryRepository,
                mock(LedgerService.class));
    }

    @Test
    void postgresUniqueViolationWithUnavailableConstraintMetadataIsStillReportedAsDuplicate() {
        when(settlementRepository.existsByOrderId(1001L)).thenReturn(false);
        ConstraintViolationException uniqueViolation = new ConstraintViolationException(
        "duplicate order settlement",
        new SQLException("duplicate key violates uk_settlement_order", "23505"),
        "insert into order_settlements",
        null);
        when(settlementRepository.saveAndFlush(any(OrderSettlement.class)))
        .thenThrow(new DataIntegrityViolationException("duplicate order", uniqueViolation));

        assertThrows(OrderAlreadySettledException.class,
        () -> service.processSettlement(request("DELIVERED")));
        verifyNoInteractions(supplierWalletRepository, merchantWalletRepository, transactionHistoryRepository);
    }

    @Test
    void simultaneousSettlementAttemptsRelyOnUniqueConstraintAndOnlyOneCreditsWallets() throws Exception {
        CountDownLatch bothPrechecksComplete = new CountDownLatch(2);
        AtomicBoolean orderInserted = new AtomicBoolean();
        when(settlementRepository.existsByOrderId(1001L)).thenAnswer(invocation -> {
            bothPrechecksComplete.countDown();
            if (!bothPrechecksComplete.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Concurrent prechecks did not synchronize");
            }
            return false;
        });
        when(settlementRepository.saveAndFlush(any(OrderSettlement.class))).thenAnswer(invocation -> {
            if (orderInserted.compareAndSet(false, true)) {
                return invocation.getArgument(0);
            }
            ConstraintViolationException uniqueViolation = new ConstraintViolationException(
                    "duplicate order settlement",
                    new SQLException("duplicate key", "23505"),
                    "insert into order_settlements",
                    "uk_settlement_order");
            throw new DataIntegrityViolationException("duplicate order", uniqueViolation);
        });

        SupplierWallet supplierWallet = new SupplierWallet();
        supplierWallet.setSupplierId("sup_10");
        MerchantWallet merchantWallet = new MerchantWallet();
        merchantWallet.setMerchantId("mrc_20");
        when(supplierWalletRepository.findBySupplierIdForUpdate("sup_10")).thenReturn(Optional.of(supplierWallet));
        when(merchantWalletRepository.findByMerchantIdForUpdate("mrc_20")).thenReturn(Optional.of(merchantWallet));
        when(supplierWalletRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(merchantWalletRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(transactionHistoryRepository.save(any(TransactionHistory.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(transactionRepository.save(any(Transaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Object> first = executor.submit(() -> processSettlementResult());
            Future<Object> second = executor.submit(() -> processSettlementResult());
            List<Object> results = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));

            assertEquals(1, results.stream().filter(SettlementResponseDTO.class::isInstance).count());
            assertEquals(1, results.stream().filter(OrderAlreadySettledException.class::isInstance).count());
            assertEquals(new BigDecimal("20.00"), supplierWallet.getTotalEarnings());
            assertEquals(BigDecimal.ZERO, supplierWallet.getAvailableBalance());
            assertEquals(new BigDecimal("13.50"), merchantWallet.getAvailableBalance());
            verify(supplierWalletRepository, times(1)).save(supplierWallet);
            verify(merchantWalletRepository, times(1)).save(merchantWallet);
            verify(transactionHistoryRepository, times(3)).save(any(TransactionHistory.class));
            verify(transactionRepository, times(3)).save(any(Transaction.class));
        } finally {
            executor.shutdownNow();
        }
    }

    private Object processSettlementResult() {
        try {
            return service.processSettlement(request("DELIVERED"));
        } catch (OrderAlreadySettledException duplicate) {
            return duplicate;
        }
    }

    private SettlementRequestDTO request(String status) {
        SettlementRequestDTO request = new SettlementRequestDTO();
        request.setOrderId(1001L);
        request.setSupplierId("sup_10");
        request.setMerchantId("mrc_20");
        request.setSupplierPrice(new BigDecimal("20.00"));
        request.setSellingPrice(new BigDecimal("35.00"));
        request.setOrderStatus(status);
        return request;
    }
}
