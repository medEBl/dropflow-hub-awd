package com.dropflow.support.event.dto;

import com.dropflow.support.event.EventLevel;
import com.dropflow.support.event.EventSource;
import com.dropflow.support.event.SystemEventLog;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.Map;

/** One line of the event log. */
public record EventResponse(
        @Schema(example = "evt_3d77fc5726fc4ab1a7d868e4ab99c96f") String id,
        @Schema(example = "ORDER_CONFIRMED") String eventType,
        EventSource source,
        EventLevel level,
        @Schema(example = "orders.confirmed") String routingKey,
        @Schema(example = "99") String orderId,
        @Schema(example = "mrc_007") String merchantId,
        Instant occurredAt,
        Instant receivedAt,
        @Schema(description = "The message as sent by the service, customer data masked") Map<String, Object> payload) {

    public static EventResponse from(SystemEventLog e) {
        return new EventResponse(e.getId(), e.getEventType(), e.getSource(), e.getLevel(), e.getRoutingKey(),
                e.getOrderId(), e.getMerchantId(), e.getOccurredAt(), e.getReceivedAt(), e.getPayload());
    }
}
