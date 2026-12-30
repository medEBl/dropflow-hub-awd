package tn.esprit.autoloc.transactionservice.monitoring;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

/** Compares before and after: the test database may already hold rows. Everything is rolled back. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class FinanceMetricsTest {

    @Autowired private JdbcTemplate jdbc;
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private FinanceMetrics metrics;

    @BeforeEach
    void createMetrics() {
        metrics = new FinanceMetrics(jdbc, registry);
        metrics.refresh();
    }

    @Test
    void countsPaidOrdersAndIgnoresRefundedOnes() {
        double sales = value("money.tnd", "share", "sales");
        double commission = value("money.tnd", "share", "commission");
        double refunded = value("orders", "status", "REVERSED");

        settlement(-1, "PROCESSED");
        settlement(-2, "REVERSED");
        metrics.refresh();

        assertEquals(sales + 100, value("money.tnd", "share", "sales"), 0.001);
        assertEquals(commission + 4, value("money.tnd", "share", "commission"), 0.001);
        assertEquals(refunded + 1, value("orders", "status", "REVERSED"));
    }

    @Test
    void showsHowLongTheOldestRequestHasWaited() {
        double requested = value("payouts.tnd", "status", "REQUESTED");
        payout("mrc_metrics", "25.00", LocalDateTime.now().minusYears(5));
        metrics.refresh();

        assertEquals(requested + 25, value("payouts.tnd", "status", "REQUESTED"), 0.001);
        assertTrue(value("payouts.oldest.wait.seconds", "status", "REQUESTED") >= 5 * 365 * 86_400.0);
    }

    @Test
    void aRequestReservesTheBalanceWithoutMakingAGap() {
        double gap = value("gap.tnd", "check", "balances");
        jdbc.update("insert into ledger_entries (order_id, account, debit, credit, posted_at) values "
                + "(-3, 'COD', 60, 0, now()), (-3, 'MERCHANT:mrc_metrics', 0, 60, now())");
        wallet("mrc_metrics", "35.00");
        payout("mrc_metrics", "25.00", LocalDateTime.now());
        metrics.refresh();
        assertEquals(gap, value("gap.tnd", "check", "balances"), 0.001);

        jdbc.update("update merchant_wallets set available_balance = 45 where merchant_id = 'mrc_metrics'");
        metrics.refresh();
        assertEquals(gap + 10, value("gap.tnd", "check", "balances"), 0.001);
    }

    @Test
    void twoOppositeErrorsInTheLedgerDoNotHideEachOther() {
        double gap = value("gap.tnd", "check", "ledger");
        jdbc.update("insert into ledger_entries (order_id, account, debit, credit, posted_at) values "
                + "(-4, 'COD', 7, 0, now()), (-5, 'COD', 0, 7, now())");
        metrics.refresh();
        assertEquals(gap + 14, value("gap.tnd", "check", "ledger"), 0.001);
    }

    @Test
    void showsNoFigureRatherThanAnOldOneWhenTheDatabaseIsDown() {
        JdbcTemplate broken = mock(JdbcTemplate.class);
        doThrow(new DataAccessResourceFailureException("down")).when(broken).query(anyString(), any(RowCallbackHandler.class));
        SimpleMeterRegistry other = new SimpleMeterRegistry();
        new FinanceMetrics(broken, other).refresh();
        assertTrue(Double.isNaN(other.get("dropflow.finance.money.tnd").tag("share", "sales").gauge().value()));
    }

    private double value(String name, String tag, String tagValue) {
        return registry.get("dropflow.finance." + name).tag(tag, tagValue).gauge().value();
    }

    private void settlement(long orderId, String status) {
        jdbc.update("insert into order_settlements (order_id, merchant_id, selling_price, supplier_price, margin, commission_rate, "
                + "platform_commission, merchant_earning, supplier_earning, status, created_at) "
                + "values (?, 'mrc_metrics', 100, 60, 40, 0.10, 4, 36, 60, ?, now())", orderId, status);
    }

    private void payout(String merchantId, String amount, LocalDateTime requestedAt) {
        jdbc.update("insert into payouts (owner_id, wallet_type, amount, status, requested_at) "
                + "values (?, 'MERCHANT', cast(? as numeric), 'REQUESTED', ?)", merchantId, amount, requestedAt);
    }

    private void wallet(String merchantId, String balance) {
        jdbc.update("insert into merchant_wallets (merchant_id, total_earnings, available_balance, created_at, updated_at) "
                + "values (?, 60, cast(? as numeric), now(), now())", merchantId, balance);
    }
}
