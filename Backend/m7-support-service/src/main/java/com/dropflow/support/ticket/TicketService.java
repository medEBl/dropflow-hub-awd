package com.dropflow.support.ticket;

import com.dropflow.support.exception.MissingMerchantException;
import com.dropflow.support.exception.TicketNotFoundException;
import com.dropflow.support.notification.NotificationService;
import com.dropflow.support.security.CurrentUser;
import com.dropflow.support.ticket.dto.CreateTicketRequest;
import com.dropflow.support.ticket.dto.TicketResponse;
import com.dropflow.support.ticket.dto.UpdateTicketRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;

/** Ticket rules. A merchant only sees its own tickets; support and admin see all of them. */
@Service
@RequiredArgsConstructor
public class TicketService {

    private final MarketingTicketRepository repository;
    private final MongoTemplate mongo;
    private final CurrentUser currentUser;
    private final NotificationService notifications;
    private final Clock clock;

    public TicketResponse create(CreateTicketRequest request) {
        String merchantId = currentUser.merchantScope().orElse(request.merchantId());
        if (merchantId == null || merchantId.isBlank()) {
            throw new MissingMerchantException();
        }
        MarketingTicket ticket = new MarketingTicket(merchantId.trim(), currentUser.username(), request.platform(),
                request.subject().trim(), request.message().trim(), request.dailyBudget(), clock.instant());
        MarketingTicket saved = repository.save(ticket);
        notifications.ticketOpened(saved);
        return TicketResponse.from(saved);
    }

    /** Newest first; a null filter is ignored. */
    public List<TicketResponse> list(TicketStatus status, String merchantId) {
        String visibleMerchant = currentUser.merchantScope().orElse(merchantId);
        Query query = new Query().with(Sort.by(Sort.Direction.DESC, "createdAt"));
        if (status != null) {
            query.addCriteria(Criteria.where("status").is(status));
        }
        if (visibleMerchant != null && !visibleMerchant.isBlank()) {
            query.addCriteria(Criteria.where("merchantId").is(visibleMerchant));
        }
        return mongo.find(query, MarketingTicket.class).stream().map(TicketResponse::from).toList();
    }

    public TicketResponse get(String id) {
        return TicketResponse.from(visible(id));
    }

    public TicketResponse update(String id, UpdateTicketRequest request) {
        MarketingTicket ticket = visible(id);
        ticket.edit(request.platform(), request.subject().trim(), request.message().trim(), request.dailyBudget(), clock.instant());
        return TicketResponse.from(repository.save(ticket));
    }

    public void delete(String id) {
        MarketingTicket ticket = visible(id);
        ticket.requireUnanswered();
        repository.delete(ticket);   // checks the version: an answer arriving at the same moment gives a 409
        notifications.ticketDeleted(ticket);
    }

    public TicketResponse reply(String id, String message) {
        MarketingTicket ticket = visible(id);
        ticket.reply(currentUser.username(), message.trim(), clock.instant());
        MarketingTicket saved = repository.save(ticket);
        notifications.ticketAnswered(saved);
        return TicketResponse.from(saved);
    }

    public TicketResponse close(String id) {
        MarketingTicket ticket = visible(id);
        ticket.close(currentUser.username(), clock.instant());
        return TicketResponse.from(repository.save(ticket));
    }

    /** Another merchant's ticket is answered 404, as if it did not exist. */
    private MarketingTicket visible(String id) {
        return repository.findById(id)
                .filter(ticket -> currentUser.merchantScope().map(own -> own.equals(ticket.getMerchantId())).orElse(true))
                .orElseThrow(() -> new TicketNotFoundException(id));
    }
}
