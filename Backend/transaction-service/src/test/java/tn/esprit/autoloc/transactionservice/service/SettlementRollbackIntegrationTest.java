package tn.esprit.autoloc.transactionservice.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.context.ActiveProfiles;
import tn.esprit.autoloc.transactionservice.dto.SettlementRequestDTO;
import tn.esprit.autoloc.transactionservice.dto.OrderDeliveredEvent;
import tn.esprit.autoloc.transactionservice.entity.OrderSettlement;
import tn.esprit.autoloc.transactionservice.entity.Transaction;
import tn.esprit.autoloc.transactionservice.enums.TransactionType;
import tn.esprit.autoloc.transactionservice.enums.WalletType;
import tn.esprit.autoloc.transactionservice.repository.MerchantWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.OrderSettlementRepository;
import tn.esprit.autoloc.transactionservice.repository.TransactionHistoryRepository;
import tn.esprit.autoloc.transactionservice.repository.SupplierWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.TransactionRepository;
import tn.esprit.autoloc.transactionservice.listener.OrderDeliveredListener;
import tn.esprit.autoloc.transactionservice.service.WalletService;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class SettlementRollbackIntegrationTest {

    private static final AtomicLong TEST_IDS = new AtomicLong(System.currentTimeMillis() * 1_000);

    @Autowired private SettlementService settlementService;
    @Autowired private TransactionHistoryRepository transactionHistoryRepository;
    @Autowired private OrderSettlementRepository settlementRepository;
    @Autowired private SupplierWalletRepository supplierWalletRepository;
    @Autowired private MerchantWalletRepository merchantWalletRepository;
    @Autowired private TransactionRepository transactionRepository;
    @Autowired private OrderDeliveredListener orderDeliveredListener;
    @Autowired private WalletService walletService;
    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    @Transactional
    void duplicateDeliveryEventsCreateOneSettlementAndOneSetOfLedgerEntries() {
        long orderId = nextTestId();
        long supplierId = nextTestId();
        long merchantId = nextTestId();
        OrderDeliveredEvent event = new OrderDeliveredEvent(
                orderId,
                supplierId,
                merchantId,
                new BigDecimal("20.00"),
                new BigDecimal("35.00"),
                "DELIVERED");

        orderDeliveredListener.handleOrderDelivered(event);
        orderDeliveredListener.handleOrderDelivered(event);

        OrderSettlement settlement = settlementRepository.findByOrderId(orderId).orElseThrow();
        assertEquals(new BigDecimal("20.00"), settlement.getSupplierEarning());
        assertEquals(new BigDecimal("13.50"), settlement.getMerchantEarning());
        assertEquals(new BigDecimal("1.50"), settlement.getPlatformCommission());
        assertEquals(3, transactionHistoryRepository.findByOrderId(orderId).size());
        assertEquals(3, transactionRepository.findByOrderId(orderId).size());
        assertEquals(new BigDecimal("20.00"),
                walletService.getSupplierHistory(supplierId).get(0).getAmount());
        assertEquals(new BigDecimal("20.00"),
                supplierWalletRepository.findBySupplierId(supplierId).orElseThrow().getTotalEarnings());
        assertEquals(new BigDecimal("0.00"),
                supplierWalletRepository.findBySupplierId(supplierId).orElseThrow().getAvailableBalance());
        assertEquals(new BigDecimal("13.50"),
                merchantWalletRepository.findByMerchantId(merchantId).orElseThrow().getAvailableBalance());
    }

    @Test
    void persistenceFailureRollsBackSettlementAndWalletChanges() {
        long orderId = nextTestId();
        long supplierId = nextTestId();
        long merchantId = nextTestId();
        try {
            Transaction existingMovement = new Transaction();
            existingMovement.setOrderId(orderId);
            existingMovement.setOwnerId(supplierId);
            existingMovement.setWalletType(WalletType.SUPPLIER);
            existingMovement.setTransactionType(TransactionType.SUPPLIER_EARNING);
            existingMovement.setAmount(new BigDecimal("20.00"));
            transactionRepository.saveAndFlush(existingMovement);

            SettlementRequestDTO request = new SettlementRequestDTO();
            request.setOrderId(orderId);
            request.setSupplierId(supplierId);
            request.setMerchantId(merchantId);
            request.setSupplierPrice(new BigDecimal("20.00"));
            request.setSellingPrice(new BigDecimal("35.00"));
            request.setOrderStatus("DELIVERED");

            assertThrows(RuntimeException.class, () -> settlementService.processSettlement(request));

            assertFalse(settlementRepository.existsByOrderId(orderId));
            assertFalse(supplierWalletRepository.existsBySupplierId(supplierId));
            assertFalse(merchantWalletRepository.existsByMerchantId(merchantId));
            assertTrue(transactionHistoryRepository.findByOrderId(orderId).isEmpty());
            assertEquals(1, transactionRepository.findByOrderId(orderId).size(),
                    "Only the deliberately pre-existing conflicting ledger row should remain");
        } finally {
            cleanupTestRows(orderId, supplierId, merchantId);
        }
    }

    @Test
    void simultaneousDeliveryEventsCreateOnlyOneSettlementAndLedgerSet() throws Exception {
        long orderId = nextTestId();
        long supplierId = nextTestId();
        long merchantId = nextTestId();
        OrderDeliveredEvent event = new OrderDeliveredEvent(
                orderId,
                supplierId,
                merchantId,
                new BigDecimal("20.00"),
                new BigDecimal("35.00"),
                "DELIVERED");
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<?> first = executor.submit(() -> deliverTogether(event, ready, start));
            Future<?> second = executor.submit(() -> deliverTogether(event, ready, start));
            assertTrue(ready.await(5, TimeUnit.SECONDS), "Both delivery threads should be ready");
            start.countDown();
            first.get(20, TimeUnit.SECONDS);
            second.get(20, TimeUnit.SECONDS);

            OrderSettlement settlement = settlementRepository.findByOrderId(orderId).orElseThrow();
            assertEquals(new BigDecimal("20.00"), settlement.getSupplierEarning());
            assertEquals(new BigDecimal("13.50"), settlement.getMerchantEarning());
            assertEquals(new BigDecimal("1.50"), settlement.getPlatformCommission());
            assertEquals(3, transactionHistoryRepository.findByOrderId(orderId).size());
            assertEquals(3, transactionRepository.findByOrderId(orderId).size());
            assertEquals(new BigDecimal("20.00"),
                    supplierWalletRepository.findBySupplierId(supplierId).orElseThrow().getTotalEarnings());
            assertEquals(new BigDecimal("13.50"),
                    merchantWalletRepository.findByMerchantId(merchantId).orElseThrow().getAvailableBalance());
        } finally {
            start.countDown();
            executor.shutdownNow();
            cleanupTestRows(orderId, supplierId, merchantId);
        }
    }

    private void deliverTogether(OrderDeliveredEvent event, CountDownLatch ready, CountDownLatch start) {
        ready.countDown();
        try {
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Concurrent delivery start was not released");
            }
            orderDeliveredListener.handleOrderDelivered(event);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Concurrent delivery was interrupted", interrupted);
        }
    }

    private long nextTestId() {
        return TEST_IDS.incrementAndGet();
    }

    private void cleanupTestRows(long orderId, long supplierId, long merchantId) {
        jdbcTemplate.update("delete from transaction_history where order_id = ?", orderId);
        jdbcTemplate.update("delete from transactions where order_id = ?", orderId);
        jdbcTemplate.update("delete from order_settlements where order_id = ?", orderId);
        jdbcTemplate.update("delete from supplier_wallets where supplier_id = ?", supplierId);
        jdbcTemplate.update("delete from merchant_wallets where merchant_id = ?", merchantId);
    }
}
