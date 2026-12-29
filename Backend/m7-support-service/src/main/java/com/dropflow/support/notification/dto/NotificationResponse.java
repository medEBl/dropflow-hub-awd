package com.dropflow.support.notification.dto;

import com.dropflow.support.event.EventLevel;
import com.dropflow.support.notification.Notification;
import com.dropflow.support.notification.NotificationTopic;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/** One notification, as seen by the caller. */
public record NotificationResponse(
        String id,
        NotificationTopic topic,
        EventLevel level,
        @Schema(example = "Commande #99 livrée") String message,
        @Schema(description = "Order, exchange, product or ticket to open; may be null", example = "99") String targetId,
        Instant createdAt,
        boolean read) {

    public static NotificationResponse from(Notification n, String username) {
        return new NotificationResponse(n.getId(), n.getTopic(), n.getLevel(), n.getMessage(), n.getTargetId(),
                n.getCreatedAt(), n.getReadBy() != null && n.getReadBy().contains(username));
    }
}
