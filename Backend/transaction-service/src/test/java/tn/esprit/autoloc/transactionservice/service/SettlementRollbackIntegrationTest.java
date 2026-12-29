package tn.esprit.autoloc.transactionservice.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.context.ActiveProfiles;
import tn.esprit.autoloc.transactionservice.dto.SettlementRequestDTO;
import tn.esprit.autoloc.transactionservice.client.OrderView;
import tn.esprit.autoloc.transactionservice.client.OrdersClient;
import tn.esprit.autoloc.transactionservice.client.ProductView;
import tn.esprit.autoloc.transactionservice.client.ProductsClient;
import tn.esprit.autoloc.transactionservice.dto.CommissionRuleDTO;
import tn.esprit.autoloc.transactionservice.dto.ParcelDeliveredEvent;
import tn.esprit.autoloc.transactionservice.dto.PayoutRequestDTO;
import tn.esprit.autoloc.transactionservice.dto.RefundRequestDTO;
import tn.esprit.autoloc.transactionservice.entity.LedgerEntry;
import tn.esprit.autoloc.transactionservice.enums.CommissionRuleType;
import tn.esprit.autoloc.transactionservice.enums.PayoutStatus;
import tn.esprit.autoloc.transactionservice.exception.InsufficientBalanceException;
import tn.esprit.autoloc.transactionservice.exception.InvalidPayoutStatusTransitionException;
import tn.esprit.autoloc.transactionservice.repository.LedgerEntryRepository;
import tn.esprit.autoloc.transactionservice.entity.OrderSettlement;
import tn.esprit.autoloc.transactionservice.entity.Transaction;
import tn.esprit.autoloc.transactionservice.enums.TransactionType;
import tn.esprit.autoloc.transactionservice.enums.WalletType;
import tn.esprit.autoloc.transactionservice.repository.MerchantWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.OrderSettlementRepository;
import tn.esprit.autoloc.transactionservice.repository.TransactionHistoryRepository;
import tn.esprit.autoloc.transactionservice.repository.SupplierWalletRepository;
import tn.esprit.autoloc.transactionservice.repository.TransactionRepository;
import tn.esprit.autoloc.transactionservice.listener.ParcelDeliveredListener;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tn.esprit.autoloc.transactionservice.service.WalletService;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.mockito.Mockito.when;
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
    @Autowired private ParcelDeliveredListener parcelDeliveredListener;
    @Autowired private LedgerEntryRepository ledgerEntryRepository;
    @Autowired private PayoutService payoutService;
    @Autowired private RefundService refundService;
    @Autowired private CommissionService commissionService;
    @MockitoBean private OrdersClient ordersClient;
    @MockitoBean private ProductsClient productsClient;
    @Autowired private WalletService walletService;
    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    @Transactional
    void duplicateDeliveryEventsCreateOneSettlementAndOneSetOfLedgerEntries() {
        long orderId = nextTestId();
        String supplierId = "sup_it_" + nextTestId();
        String merchantId = "mrc_it_" + nextTestId();
        ParcelDeliveredEvent event = delivery(orderId, supplierId, merchantId, "20.00", "35.00");

        parcelDeliveredListener.onParcelDelivered(event);
        parcelDeliveredListener.onParcelDelivered(event);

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

    /** The presentation's order: two suppliers, then a payout, its rejection and a refund. The ledger always balances. */
    @Test
    @Transactional
    void severalSuppliersPayoutAndRefundKeepWalletAndLedgerConsistent() {
        long orderId = nextTestId();
        String merchantId = "mrc_it_" + nextTestId();
        when(ordersClient.findOrder(orderId)).thenReturn(new OrderView(orderId, merchantId, "CONFIRMED", List.of(
                new OrderView.Item("P-A", "A-1", 2), new OrderView.Item("P-B", null, 1))));
        when(productsClient.findProduct("P-A")).thenReturn(product("P-A", "sup_a" + orderId, "A-1", "20.00"));
        when(productsClient.findProduct("P-B")).thenReturn(product("P-B", "sup_b" + orderId, "B-1", "25.000"));

        parcelDeliveredListener.onParcelDelivered(
                new ParcelDeliveredEvent("PARCEL_DELIVERED", orderId, "TRK", new BigDecimal("129.00"), Instant.now()));

        assertEquals(new BigDecimal("40.00"),
                supplierWalletRepository.findBySupplierId("sup_a" + orderId).orElseThrow().getTotalEarnings());
        assertEquals(new BigDecimal("25.00"),
                supplierWalletRepository.findBySupplierId("sup_b" + orderId).orElseThrow().getTotalEarnings());
        assertEquals(new BigDecimal("57.60"), balance(merchantId));
        assertNull(settlementRepository.findByOrderId(orderId).orElseThrow().getSupplierId());
        assertEquals(4, transactionHistoryRepository.findByOrderId(orderId).size());
        assertLedgerBalances(orderId, 5);

        PayoutRequestDTO request = new PayoutRequestDTO();
        request.setAmount(new BigDecimal("50.00"));
        request.setIdempotencyKey("it-" + orderId);
        long payoutId = payoutService.requestPayout(merchantId, request).getId();
        assertEquals(new BigDecimal("7.60"), balance(merchantId));
        payoutService.decide(payoutId, PayoutStatus.APPROVED, null);
        assertThrows(InvalidPayoutStatusTransitionException.class,
                () -> payoutService.decide(payoutId, PayoutStatus.APPROVED, null));
        assertEquals(1, payoutService.list(merchantId, PayoutStatus.APPROVED).size());
        assertEquals(0, payoutService.list(merchantId, PayoutStatus.REQUESTED).size());
        assertTrue(payoutService.list(null, null).size() >= 1);

        RefundRequestDTO refund = new RefundRequestDTO();
        refund.setOrderId(orderId);
        assertThrows(InsufficientBalanceException.class, () -> refundService.refundOrder(refund));
        payoutService.decide(payoutId, PayoutStatus.REJECTED, "IBAN");
        assertEquals(new BigDecimal("57.60"), balance(merchantId));
        var before = settlementService.report(LocalDate.now(), LocalDate.now());
        refundService.refundOrder(refund);
        assertEquals(new BigDecimal("0.00"), balance(merchantId));
        assertLedgerBalances(orderId, 7);
        var after = settlementService.report(LocalDate.now(), LocalDate.now());
        assertEquals(before.settledOrders() - 1, after.settledOrders());
    }

    @Test
    @Transactional
    void latestCommissionRuleApplies() {
        commissionService.create(new CommissionRuleDTO(null, CommissionRuleType.SALE, new BigDecimal("0.10"), null));
        commissionService.create(new CommissionRuleDTO(null, CommissionRuleType.SALE, new BigDecimal("0.50"),
                LocalDate.now().plusDays(1)));
        long orderId = nextTestId();
        parcelDeliveredListener.onParcelDelivered(delivery(orderId, "sup_it", "mrc_it" + orderId, "65.00", "129.00"));

        assertEquals(new BigDecimal("12.90"),
                settlementRepository.findByOrderId(orderId).orElseThrow().getPlatformCommission());
        assertEquals(new BigDecimal("51.10"), balance("mrc_it" + orderId));
    }

    @Test
    void persistenceFailureRollsBackSettlementAndWalletChanges() {
        long orderId = nextTestId();
        String supplierId = "sup_it_" + nextTestId();
        String merchantId = "mrc_it_" + nextTestId();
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
        String supplierId = "sup_it_" + nextTestId();
        String merchantId = "mrc_it_" + nextTestId();
        ParcelDeliveredEvent event = delivery(orderId, supplierId, merchantId, "20.00", "35.00");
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

    private void deliverTogether(ParcelDeliveredEvent event, CountDownLatch ready, CountDownLatch start) {
        ready.countDown();
        try {
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Concurrent delivery start was not released");
            }
            parcelDeliveredListener.onParcelDelivered(event);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Concurrent delivery was interrupted", interrupted);
        }
    }

    /** M3 and M1 answers for an order with one product. */
    private ParcelDeliveredEvent delivery(long orderId, String supplierId, String merchantId, String price, String cod) {
        when(ordersClient.findOrder(orderId)).thenReturn(new OrderView(orderId, merchantId, "CONFIRMED",
                List.of(new OrderView.Item("P" + orderId, "S", 1))));
        when(productsClient.findProduct("P" + orderId)).thenReturn(product("P" + orderId, supplierId, "S", price));
        return new ParcelDeliveredEvent("PARCEL_DELIVERED", orderId, "TRK", new BigDecimal(cod), Instant.now());
    }

    private static ProductView product(String id, String supplierId, String sku, String price) {
        return new ProductView(id, supplierId, List.of(new ProductView.Variant(sku, new BigDecimal(price))));
    }

    private BigDecimal balance(String merchantId) {
        return merchantWalletRepository.findByMerchantId(merchantId).orElseThrow().getAvailableBalance();
    }

    private void assertLedgerBalances(long orderId, int lines) {
        List<LedgerEntry> entries = ledgerEntryRepository.findByOrderIdOrderById(orderId);
        assertEquals(lines, entries.size());
        assertEquals(0, entries.stream().map(line -> line.getDebit().subtract(line.getCredit()))
                .reduce(BigDecimal.ZERO, BigDecimal::add).signum());
    }

    private long nextTestId() {
        return TEST_IDS.incrementAndGet();
    }

    private void cleanupTestRows(long orderId, String supplierId, String merchantId) {
        jdbcTemplate.update("delete from transaction_history where order_id = ?", orderId);
        jdbcTemplate.update("delete from ledger_entries where order_id = ?", orderId);
        jdbcTemplate.update("delete from transactions where order_id = ?", orderId);
        jdbcTemplate.update("delete from order_settlements where order_id = ?", orderId);
        jdbcTemplate.update("delete from supplier_wallets where supplier_id = ?", supplierId);
        jdbcTemplate.update("delete from merchant_wallets where merchant_id = ?", merchantId);
    }
}
