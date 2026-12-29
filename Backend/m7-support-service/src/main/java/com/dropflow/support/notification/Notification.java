package com.dropflow.support.notification;

import com.dropflow.support.event.EventLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Set;

/**
 * One short message for one {@link Recipient}. The id is built from the event and the recipient: the same event
 * delivered twice by RabbitMQ cannot notify twice. MongoDB erases it by itself after 30 days.
 */
@Getter
@Builder
@AllArgsConstructor
@Document("notification")
@CompoundIndex(name = "recipient_createdAt", def = "{'recipient': 1, 'createdAt': -1}")
public class Notification {

    @Id
    private final String id;
    private final String recipient;
    private final NotificationTopic topic;
    private final EventLevel level;
    /** Ready to display, in French like the site. */
    private final String message;
    /** Order, exchange, product or ticket to open; null when there is none. */
    private final String targetId;
    @Indexed(expireAfter = "30d")
    private final Instant createdAt;
    /** Usernames who have read it: a role is shared by several people, each one has its own unread list. */
    private final Set<String> readBy;
}
