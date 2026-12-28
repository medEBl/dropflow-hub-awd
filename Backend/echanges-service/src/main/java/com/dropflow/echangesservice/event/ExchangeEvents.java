package com.dropflow.echangesservice.event;

/** Names shared with the consumers (M4, M1, M7). See Documentation/contracts/m6.md section 7. */
public final class ExchangeEvents {

    /** The team's shared topic exchange (also used by M1, M2, M3). Consumers bind their own queues to it. */
    public static final String EXCHANGE = "dropflow.events.topic";

    public static final String APPROVED_ROUTING_KEY = "exchange.approved";
    public static final String LOGGED_ROUTING_KEY = "exchange.logged";

    /** Value of the __TypeId__ header, so a consumer can map it to its own class (no shared Java class needed). */
    public static final String APPROVED_TYPE = "EXCHANGE_APPROVED";
    public static final String LOGGED_TYPE = "EXCHANGE_LOGGED";

    private ExchangeEvents() {
    }
}
