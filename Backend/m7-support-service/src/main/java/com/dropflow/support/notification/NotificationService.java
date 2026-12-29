package com.dropflow.support.notification;

import com.dropflow.support.event.EventLevel;
import com.dropflow.support.event.SystemEventLog;
import com.dropflow.support.exception.NotificationNotFoundException;
import com.dropflow.support.notification.NotificationRules.Draft;
import com.dropflow.support.notification.dto.NotificationList;
import com.dropflow.support.notification.dto.NotificationResponse;
import com.dropflow.support.security.CurrentUser;
import com.dropflow.support.security.Roles;
import com.dropflow.support.ticket.MarketingTicket;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.Set;

/** Saves the notifications, then sends them live. Saved first: somebody offline finds them at the next visit. */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private static final int LATEST = 30;

    private final MongoTemplate mongo;
    private final NotificationStream stream;
    private final CurrentUser currentUser;
    private final Clock clock;

    /** Can be called again for the same event (RabbitMQ retry): what was already saved is skipped. */
    public void notifyAbout(SystemEventLog event) {
        for (Draft draft : NotificationRules.of(event, ownerOf(event))) {
            save(event.getId() + "-" + draft.recipient().replace(':', '-'), draft);   // no '/': the id is used in a URL
        }
    }

    public void ticketOpened(MarketingTicket ticket) {
        saveForTicket(ticket, "opened", Recipient.role(Roles.SUPPORT), "Nouvelle question : " + ticket.getSubject());
    }

    public void ticketAnswered(MarketingTicket ticket) {
        saveForTicket(ticket, "reply-" + ticket.getReplies().size(), Recipient.merchant(ticket.getMerchantId()),
                "Un conseiller a répondu : " + ticket.getSubject());
    }

    /** The question no longer exists: its notification would open an empty page. */
    public void ticketDeleted(MarketingTicket ticket) {
        neverBlocking(() -> mongo.remove(Query.query(Criteria.where("topic").is(NotificationTopic.TICKET)
                .and("targetId").is(ticket.getId())), Notification.class));
    }

    public NotificationList latest() {
        Query latest = mine().with(Sort.by(Sort.Direction.DESC, "createdAt", "_id")).limit(LATEST);
        String username = currentUser.username();
        List<NotificationResponse> items = mongo.find(latest, Notification.class).stream()
                .map(n -> NotificationResponse.from(n, username)).toList();
        return new NotificationList(items, mongo.count(unread(username), Notification.class));
    }

    /** Somebody else's notification is answered 404, as if it did not exist. */
    public void markRead(String id) {
        Query one = mine().addCriteria(Criteria.where("_id").is(id));
        if (mongo.updateFirst(one, read(), Notification.class).getMatchedCount() == 0) {
            throw new NotificationNotFoundException(id);
        }
    }

    public void markAllRead() {
        mongo.updateMulti(unread(currentUser.username()), read(), Notification.class);
    }

    private Query mine() {
        return Query.query(Criteria.where("recipient").in(currentUser.recipients()));
    }

    private Query unread(String username) {
        return mine().addCriteria(Criteria.where("readBy").ne(username));
    }

    private Update read() {
        return new Update().addToSet("readBy", currentUser.username());
    }

    /** M4's events carry the order but not its merchant: the log already knows it from ORDER_CONFIRMED. */
    private String ownerOf(SystemEventLog event) {
        if (event.getMerchantId() != null || event.getOrderId() == null) {
            return event.getMerchantId();
        }
        SystemEventLog known = mongo.findOne(Query.query(Criteria.where("orderId").is(event.getOrderId())
                .and("merchantId").ne(null)).with(Sort.by(Sort.Direction.DESC, "occurredAt")), SystemEventLog.class);
        return known == null ? null : known.getMerchantId();
    }

    private void saveForTicket(MarketingTicket ticket, String what, String recipient, String message) {
        neverBlocking(() -> save("ticket-" + ticket.getId() + "-" + what,
                new Draft(recipient, NotificationTopic.TICKET, EventLevel.INFO, message, ticket.getId())));
    }

    private void save(String id, Draft draft) {
        Notification notification = Notification.builder()
                .id(id).recipient(draft.recipient()).topic(draft.topic()).level(draft.level())
                .message(draft.message()).targetId(draft.targetId())
                .createdAt(clock.instant()).readBy(Set.of())
                .build();
        try {
            mongo.insert(notification);
        } catch (DuplicateKeyException alreadySaved) {
            return;
        }
        stream.send(notification);
    }

    /** The ticket is already saved: a notification that fails must not turn the answer into an error. */
    private static void neverBlocking(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            log.warn("Ticket notification not updated", e);
        }
    }
}
