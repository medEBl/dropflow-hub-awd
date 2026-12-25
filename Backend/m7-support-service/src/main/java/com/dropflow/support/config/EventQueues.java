package com.dropflow.support.config;

import java.util.Map;

import static java.util.Map.entry;

/**
 * Queues read by M7 and the routing key each one receives, on the team's exchange {@code dropflow.events.topic}.
 * Names follow the team pattern {@code m<consumer>.<key>}. M1, M2 and M3 already declare theirs with the same
 * arguments (so nothing is lost while M7 is stopped); declaring them again here is harmless.
 */
public final class EventQueues {

    public static final String EXCHANGE = "dropflow.events.topic";
    public static final String DEAD_LETTER_EXCHANGE = "dropflow.events.dlx";

    // M1
    public static final String STOCK_LOW = "m7.stock.low";
    // M2
    public static final String WEBHOOKS_RECEIVED = "m7.webhooks.received";
    public static final String ORDERS_IMPORTED = "m7.orders.imported";
    public static final String WEBHOOKS_SYNC_FAILED = "m7.webhooks.sync-failed";
    // M3
    public static final String ORDERS_CONFIRMED = "m7.orders.confirmed";
    public static final String ORDERS_CANCELLED = "m7.orders.cancelled";
    // M4
    public static final String SHIPMENTS = "m7.shipments";
    // M5
    public static final String TRANSACTIONS = "m7.transactions";
    // M6
    public static final String EXCHANGE_LOGGED = "m7.exchange.logged";

    /** queue → routing key ({@code #} = everything that starts like this). */
    static final Map<String, String> BINDINGS = Map.ofEntries(
            entry(STOCK_LOW, "stock.low"),
            entry(WEBHOOKS_RECEIVED, "webhooks.received"),
            entry(ORDERS_IMPORTED, "orders.imported"),
            entry(WEBHOOKS_SYNC_FAILED, "webhooks.sync-failed"),
            entry(ORDERS_CONFIRMED, "orders.confirmed"),
            entry(ORDERS_CANCELLED, "orders.cancelled"),
            entry(SHIPMENTS, "shipment.#"),
            entry(TRANSACTIONS, "transactions.#"),
            entry(EXCHANGE_LOGGED, "exchange.logged"));

    private EventQueues() {
    }
}
