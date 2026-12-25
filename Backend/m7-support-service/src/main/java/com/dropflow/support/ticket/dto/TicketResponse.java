package com.dropflow.support.ticket.dto;

import com.dropflow.support.ticket.AdPlatform;
import com.dropflow.support.ticket.MarketingTicket;
import com.dropflow.support.ticket.TicketReply;
import com.dropflow.support.ticket.TicketStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record TicketResponse(String id, String merchantId, String createdBy, AdPlatform platform, String subject,
                             String message, BigDecimal dailyBudget, TicketStatus status, List<TicketReply> replies,
                             Instant createdAt, Instant updatedAt, String closedBy, Instant closedAt) {

    public static TicketResponse from(MarketingTicket t) {
        return new TicketResponse(t.getId(), t.getMerchantId(), t.getCreatedBy(), t.getPlatform(), t.getSubject(),
                t.getMessage(), t.getDailyBudget(), t.getStatus(), List.copyOf(t.getReplies()), t.getCreatedAt(),
                t.getUpdatedAt(), t.getClosedBy(), t.getClosedAt());
    }
}
