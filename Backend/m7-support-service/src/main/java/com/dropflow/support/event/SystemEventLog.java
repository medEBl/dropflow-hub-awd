package com.dropflow.support.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.IndexDirection;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * One business event of M1 to M6, kept as received. Never changed after it is saved.
 * The event's own id is the MongoDB {@code _id}: the same event cannot be stored twice.
 */
@Getter
@Builder
@AllArgsConstructor
@Document("system_event_log")
@CompoundIndex(name = "source_occurredAt", def = "{'source': 1, 'occurredAt': -1}")
public class SystemEventLog {

    @Id
    private final String id;
    private final String eventType;
    private final EventSource source;
    private final EventLevel level;
    private final String routingKey;
    /** Null when the event is not about an order (e.g. STOCK_LOW_ALERT). */
    @Indexed
    private final String orderId;
    private final String merchantId;
    /** When it happened in the source service. */
    @Indexed(direction = IndexDirection.DESCENDING)
    private final Instant occurredAt;
    /** When M7 stored it. */
    private final Instant receivedAt;
    /** The whole message, personal data masked. */
    private final org.bson.Document payload;
}
