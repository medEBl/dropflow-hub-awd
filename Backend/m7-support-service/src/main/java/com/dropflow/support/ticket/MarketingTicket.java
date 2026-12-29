package com.dropflow.support.ticket;

import com.dropflow.support.exception.TicketAnsweredException;
import com.dropflow.support.exception.TicketClosedException;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** A merchant asks for advice on an ad campaign; the replies are stored in the same document. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Document("marketing_ticket")
public class MarketingTicket {

    @Id
    private String id;
    /** Two people changing the same ticket at once: the second one gets a 409 instead of erasing the first change. */
    @Version
    private Long version;
    @Indexed
    private String merchantId;
    private String createdBy;
    private AdPlatform platform;
    private String subject;
    private String message;
    /** Daily budget of the campaign in TND, optional. */
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal dailyBudget;
    private TicketStatus status;
    private List<TicketReply> replies = new ArrayList<>();
    private Instant createdAt;
    private Instant updatedAt;
    private String closedBy;
    private Instant closedAt;

    public MarketingTicket(String merchantId, String createdBy, AdPlatform platform, String subject, String message,
                           BigDecimal dailyBudget, Instant now) {
        this.merchantId = merchantId;
        this.createdBy = createdBy;
        this.platform = platform;
        this.subject = subject;
        this.message = message;
        this.dailyBudget = dailyBudget;
        this.status = TicketStatus.OPEN;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void edit(AdPlatform platform, String subject, String message, BigDecimal dailyBudget, Instant now) {
        requireUnanswered();
        this.platform = platform;
        this.subject = subject;
        this.message = message;
        this.dailyBudget = dailyBudget;
        this.updatedAt = now;
    }

    /** Once someone answered, the question must stay as it was asked. */
    public void requireUnanswered() {
        if (status != TicketStatus.OPEN) {
            throw new TicketAnsweredException(id);
        }
    }

    public void reply(String author, String text, Instant now) {
        requireNotClosed();
        replies.add(new TicketReply(author, text, now));
        status = TicketStatus.ANSWERED;
        updatedAt = now;
    }

    public void close(String by, Instant now) {
        requireNotClosed();
        status = TicketStatus.CLOSED;
        closedBy = by;
        closedAt = now;
        updatedAt = now;
    }

    private void requireNotClosed() {
        if (status == TicketStatus.CLOSED) {
            throw new TicketClosedException(id);
        }
    }
}
