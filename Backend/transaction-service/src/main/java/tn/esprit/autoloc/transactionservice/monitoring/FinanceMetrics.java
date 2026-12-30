package tn.esprit.autoloc.transactionservice.monitoring;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tn.esprit.autoloc.transactionservice.enums.PayoutStatus;
import tn.esprit.autoloc.transactionservice.enums.SettlementStatus;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * The finance totals read by Prometheus (dashboard "M5 - Finance", Backend/monitoring).
 * Totals of the whole platform only: never a merchant, a supplier or an account.
 * The database is read in the background, so a slow database cannot block /actuator/prometheus.
 */
@Component
public class FinanceMetrics {

    private static final Logger log = LoggerFactory.getLogger(FinanceMetrics.class);

    private final JdbcTemplate jdbc;
    /** Empty = unknown: the metrics are NaN, never an old figure shown as the current one. */
    private volatile Map<String, Double> values = Map.of();

    public FinanceMetrics(JdbcTemplate jdbc, MeterRegistry registry) {
        this.jdbc = jdbc;
        for (String share : new String[] {"sales", "supplier", "merchant", "commission"}) {
            gauge(registry, "money.tnd", "share", share, "Money of the orders paid out, by share");
        }
        for (SettlementStatus status : SettlementStatus.values()) {
            gauge(registry, "orders", "status", status.name(), "Settled orders");
        }
        for (PayoutStatus status : PayoutStatus.values()) {
            gauge(registry, "payouts", "status", status.name(), "Payout requests");
            gauge(registry, "payouts.tnd", "status", status.name(), "Amount of the payout requests");
        }
        gauge(registry, "payouts.oldest.wait.seconds", "status", "REQUESTED", "Age of the oldest undecided payout");
        gauge(registry, "balance.tnd", "wallet", "merchant", "Money the merchants can withdraw");
        gauge(registry, "gap.tnd", "check", "ledger", "Debits that do not equal credits, 0 when the books are right");
        gauge(registry, "gap.tnd", "check", "balances", "Balances that do not match the ledger, 0 when they are right");
    }

    @Scheduled(fixedDelayString = "${dropflow.finance.metrics-interval:10s}")
    public void refresh() {
        try {
            values = read();
        } catch (DataAccessException e) {
            values = Map.of();
            log.warn("Finance metrics unavailable: {}", e.getMessage());
        }
    }

    private Map<String, Double> read() {
        Map<String, Double> read = new HashMap<>();
        for (SettlementStatus status : SettlementStatus.values()) {
            read.put(key("orders", status.name()), 0.0);
        }
        for (PayoutStatus status : PayoutStatus.values()) {
            read.put(key("payouts", status.name()), 0.0);
            read.put(key("payouts.tnd", status.name()), 0.0);
        }
        // Same rule as the finance report: a refunded order (REVERSED) no longer counts
        jdbc.query("""
                select coalesce(sum(selling_price), 0), coalesce(sum(supplier_earning), 0),
                       coalesce(sum(merchant_earning), 0), coalesce(sum(platform_commission), 0)
                from order_settlements where status = 'PROCESSED'""", row -> {
            read.put(key("money.tnd", "sales"), row.getDouble(1));
            read.put(key("money.tnd", "supplier"), row.getDouble(2));
            read.put(key("money.tnd", "merchant"), row.getDouble(3));
            read.put(key("money.tnd", "commission"), row.getDouble(4));
        });
        jdbc.query("select status, count(*) from order_settlements group by status",
                row -> { read.put(key("orders", row.getString(1)), row.getDouble(2)); });
        jdbc.query("select status, count(*), sum(amount) from payouts group by status", row -> {
            read.put(key("payouts", row.getString(1)), row.getDouble(2));
            read.put(key("payouts.tnd", row.getString(1)), row.getDouble(3));
        });
        LocalDateTime oldest = jdbc.queryForObject(
                "select min(requested_at) from payouts where status = 'REQUESTED'", LocalDateTime.class);
        read.put(key("payouts.oldest.wait.seconds", "REQUESTED"),
                oldest == null ? 0.0 : Math.max(0, Duration.between(oldest, LocalDateTime.now()).toSeconds()));
        read.put(key("balance.tnd", "merchant"),
                number("select coalesce(sum(available_balance), 0) from merchant_wallets"));
        // Every operation (an order or a payout) must have as much debit as credit
        read.put(key("gap.tnd", "ledger"), number("""
                select coalesce(sum(abs(gap)), 0) from (
                    select sum(debit) - sum(credit) as gap from ledger_entries group by order_id, payout_id) operations"""));
        // Balance = what the ledger owes the merchant, less the requests still waiting for a decision
        read.put(key("gap.tnd", "balances"), number("""
                select coalesce(sum(abs(w.available_balance
                    - coalesce((select sum(l.credit) - sum(l.debit) from ledger_entries l
                                where l.account = 'MERCHANT:' || w.merchant_id), 0)
                    + coalesce((select sum(p.amount) from payouts p
                                where p.owner_id = w.merchant_id and p.wallet_type = 'MERCHANT'
                                  and p.status = 'REQUESTED'), 0))), 0)
                from merchant_wallets w"""));
        return Map.copyOf(read);
    }

    private double number(String sql) {
        Double value = jdbc.queryForObject(sql, Double.class);
        return value == null ? 0 : value;
    }

    private void gauge(MeterRegistry registry, String name, String tag, String value, String description) {
        Gauge.builder("dropflow.finance." + name, this, metrics -> metrics.values.getOrDefault(key(name, value), Double.NaN))
                .tag(tag, value).description(description).register(registry);
    }

    private static String key(String name, String tag) {
        return name + "/" + tag;
    }
}
