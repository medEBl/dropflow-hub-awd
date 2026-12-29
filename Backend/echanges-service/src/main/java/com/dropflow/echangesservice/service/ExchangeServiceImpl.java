package com.dropflow.echangesservice.service;

import com.dropflow.echangesservice.dto.ApproveRequest;
import com.dropflow.echangesservice.dto.CancelRequest;
import com.dropflow.echangesservice.dto.CreateExchangeRequest;
import com.dropflow.echangesservice.dto.ExchangeResponse;
import com.dropflow.echangesservice.dto.ExchangeStatusResponse;
import com.dropflow.echangesservice.dto.InspectionRequest;
import com.dropflow.echangesservice.dto.RejectRequest;
import com.dropflow.echangesservice.dto.UpdateExchangeRequest;
import com.dropflow.echangesservice.entity.ExchangeRequest;
import com.dropflow.echangesservice.entity.enums.ExchangeStatus;
import com.dropflow.echangesservice.entity.enums.OrderVerification;
import com.dropflow.echangesservice.client.dto.ProductAvailability;
import com.dropflow.echangesservice.exception.DependencyUnavailableException;
import com.dropflow.echangesservice.exception.DuplicateExchangeException;
import com.dropflow.echangesservice.exception.ExchangeLockedException;
import com.dropflow.echangesservice.exception.ExchangeNotFoundException;
import com.dropflow.echangesservice.exception.InvalidStateTransitionException;
import com.dropflow.echangesservice.exception.OrderNotEligibleException;
import com.dropflow.echangesservice.exception.ReplacementSizeRequiredException;
import com.dropflow.echangesservice.exception.ReplacementUnavailableException;
import com.dropflow.echangesservice.event.ExchangeApprovedEvent;
import com.dropflow.echangesservice.event.ExchangeLoggedEvent;
import com.dropflow.echangesservice.integration.OrderAnswer;
import com.dropflow.echangesservice.integration.OrderCheck;
import com.dropflow.echangesservice.integration.OrderVerifier;
import com.dropflow.echangesservice.integration.StockChecker;
import com.dropflow.echangesservice.integration.StockMover;
import com.dropflow.echangesservice.mapper.ExchangeMapper;
import com.dropflow.echangesservice.repository.ExchangeRequestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import static com.dropflow.echangesservice.repository.ExchangeRequestSpecifications.withFilters;

/**
 * Business rules of the exchange lifecycle. Every status change goes through
 * {@link #transition}, which enforces {@link ExchangeStatus#canTransitionTo}.
 * <p>
 * Each change also raises S7 events (event package); they reach RabbitMQ only once the transaction commits.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ExchangeServiceImpl implements ExchangeService {

    private final ExchangeRequestRepository exchangeRepository;
    private final ExchangeMapper mapper;
    private final Clock clock;
    private final OrderVerifier orderVerifier;
    private final StockChecker stockChecker;
    private final StockMover stockMover;
    private final ApplicationEventPublisher events;

    @Override
    public ExchangeResponse create(CreateExchangeRequest request) {
        ExchangeRequest exchange = mapper.toEntity(request);

        if (exchangeRepository.existsByOrderIdAndProductIdAndStatusIn(
                exchange.getOrderId(), exchange.getProductId(), ExchangeStatus.openStatuses())) {
            throw new DuplicateExchangeException(exchange.getOrderId(), exchange.getProductId());
        }

        // M3 check. If commandes-service is down the fallback answers UNAVAILABLE: the request is still
        // accepted, but stays UNVERIFIED and is checked again on approval.
        OrderCheck check = askM3(exchange, HttpStatus.BAD_REQUEST);
        exchange.setStatus(ExchangeStatus.PENDING_VERIFICATION);
        exchange.setOrderVerification(check == OrderCheck.VERIFIED ? OrderVerification.VERIFIED : OrderVerification.UNVERIFIED);

        ExchangeRequest saved = exchangeRepository.save(exchange);
        events.publishEvent(ExchangeLoggedEvent.of(saved, saved.getRequestedBy(), null, Instant.now(clock)));
        log.info("Exchange {} created for order {} / product {}", saved.getId(), saved.getOrderId(), saved.getProductId());
        return mapper.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ExchangeResponse> findAll(ExchangeStatus status, String orderId, String merchantId) {
        return exchangeRepository.findAll(withFilters(status, orderId, merchantId),
                        Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")))
                .stream()
                .map(mapper::toResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ExchangeResponse findById(Long id) {
        return mapper.toResponse(load(id));
    }

    /** The order is checked again: the new quantity must still fit what the customer bought. */
    @Override
    public ExchangeResponse update(Long id, UpdateExchangeRequest request) {
        ExchangeRequest exchange = loadPending(id);
        mapper.apply(request, exchange);
        exchange.setOrderVerification(askM3(exchange, HttpStatus.BAD_REQUEST) == OrderCheck.VERIFIED
                ? OrderVerification.VERIFIED : OrderVerification.UNVERIFIED);
        log.info("Exchange {} edited", id);
        return mapper.toResponse(exchangeRepository.saveAndFlush(exchange));
    }

    /** For a request opened by mistake. One that was inspected or decided stays, for the history. */
    @Override
    public void delete(Long id) {
        exchangeRepository.delete(loadPending(id));
        log.info("Exchange {} deleted", id);
    }

    @Override
    public ExchangeStatusResponse inspect(Long id, InspectionRequest request) {
        ExchangeRequest exchange = load(id);
        transition(exchange, ExchangeStatus.INSPECTED);
        exchange.attachInspection(mapper.toEntity(request));
        exchangeRepository.saveAndFlush(exchange);
        events.publishEvent(ExchangeLoggedEvent.of(exchange, request.inspectorAgentId(), request.notes(), Instant.now(clock)));
        log.info("Exchange {} inspected by {}: {} (restock={})", id, request.inspectorAgentId(),
                request.itemCondition(), request.restockEligible());
        return mapper.toStatusResponse(exchange);
    }

    @Override
    public ExchangeStatusResponse approve(Long id, ApproveRequest request) {
        ExchangeRequest exchange = load(id);
        requireTransition(exchange, ExchangeStatus.APPROVED);
        verifyOrderBeforeApproval(exchange);
        ProductAvailability replacement = requireReplacementInStock(exchange);
        exchange.setReplacementSku(replacement.sku());
        transition(exchange, ExchangeStatus.APPROVED);
        decide(exchange, request.decidedBy(), request.comment());
        exchangeRepository.saveAndFlush(exchange);
        // After the flush: if two admins decide at once, only the one who got the row moves the stock.
        // Any failure below rolls the approval back, and the request stays INSPECTED.
        moveStock(exchange, replacement);
        // M4 ships the replacement, M7 logs it.
        events.publishEvent(ExchangeApprovedEvent.of(exchange, exchange.getDecidedAt()));
        events.publishEvent(ExchangeLoggedEvent.of(exchange, request.decidedBy(), request.comment(), exchange.getDecidedAt()));
        log.info("Exchange {} approved by {}", id, request.decidedBy());
        return mapper.toStatusResponse(exchange);
    }

    @Override
    public ExchangeStatusResponse reject(Long id, RejectRequest request) {
        ExchangeRequest exchange = load(id);
        transition(exchange, ExchangeStatus.REJECTED);
        decide(exchange, request.decidedBy(), request.reason());
        exchangeRepository.saveAndFlush(exchange);
        events.publishEvent(ExchangeLoggedEvent.of(exchange, request.decidedBy(), request.reason(), exchange.getDecidedAt()));
        log.info("Exchange {} rejected by {}: {}", id, request.decidedBy(), request.reason());
        return mapper.toStatusResponse(exchange);
    }

    @Override
    public ExchangeStatusResponse cancel(Long id, CancelRequest request) {
        ExchangeRequest exchange = load(id);
        transition(exchange, ExchangeStatus.CANCELLED);
        decide(exchange, request.cancelledBy(), request.reason());
        exchangeRepository.saveAndFlush(exchange);
        events.publishEvent(ExchangeLoggedEvent.of(exchange, request.cancelledBy(), request.reason(), exchange.getDecidedAt()));
        log.info("Exchange {} cancelled by {}", id, request.cancelledBy());
        return mapper.toStatusResponse(exchange);
    }

    private ExchangeRequest load(Long id) {
        return exchangeRepository.findWithInspectionById(id)
                .orElseThrow(() -> new ExchangeNotFoundException(id));
    }

    private ExchangeRequest loadPending(Long id) {
        ExchangeRequest exchange = load(id);
        if (exchange.getStatus() != ExchangeStatus.PENDING_VERIFICATION) {
            throw new ExchangeLockedException(id, exchange.getStatus());
        }
        return exchange;
    }

    /** Checks the order with M3 and notes which size is returned. A definite "no" is thrown with the given status. */
    private OrderCheck askM3(ExchangeRequest exchange, HttpStatus refusal) {
        OrderAnswer answer = orderVerifier.check(exchange.getOrderId(), exchange.getProductId(),
                exchange.getReturnedSku(), exchange.getQuantity());
        if (answer.check().isRejection()) {
            throw new OrderNotEligibleException(exchange.getOrderId(), exchange.getProductId(), answer.check(), refusal);
        }
        if (answer.check() == OrderCheck.VERIFIED) {
            exchange.setReturnedSku(answer.returnedSku());
        }
        return answer.check();
    }

    /**
     * A request created while M3 was down must be verified before anything is shipped; so must one created before
     * M6 stored the returned size, otherwise M1's stock could not be updated.
     */
    private void verifyOrderBeforeApproval(ExchangeRequest exchange) {
        if (exchange.getOrderVerification() == OrderVerification.VERIFIED && exchange.getReturnedSku() != null) {
            return;
        }
        OrderCheck check = askM3(exchange, HttpStatus.CONFLICT);
        if (check == OrderCheck.UNAVAILABLE) {
            throw new DependencyUnavailableException(OrderVerifier.BREAKER,
                    "Order " + exchange.getOrderId() + " could not be verified: commandes-service is unavailable, retry later");
        }
        exchange.setOrderVerification(OrderVerification.VERIFIED);
    }

    private ProductAvailability requireReplacementInStock(ExchangeRequest exchange) {
        String replacement = exchange.getReplacementProductId();
        // "The same product" means the same size too
        String wanted = replacement.equals(exchange.getProductId()) ? exchange.getReturnedSku() : replacement;
        ProductAvailability availability = stockChecker.availability(wanted, exchange.getQuantity())
                .orElseThrow(() -> m1Unavailable("Stock of " + wanted + " could not be checked"));
        if (!availability.available()) {
            throw new ReplacementUnavailableException(wanted, exchange.getQuantity(), availability.stock());
        }
        if (availability.sku() == null) {
            throw new ReplacementSizeRequiredException(wanted);
        }
        return availability;
    }

    /**
     * Takes the replacement out of M1's stock, then puts the returned item back if the inspection allows it.
     * If the second call fails, approving again is safe: M1 recognises the reference and does not deduct twice.
     */
    private void moveStock(ExchangeRequest exchange, ProductAvailability replacement) {
        String reference = stockReference(exchange);
        int quantity = exchange.getQuantity();

        switch (stockMover.deduct(replacement.productId(), replacement.sku(), quantity, reference)) {
            case DONE -> { }
            case INSUFFICIENT_STOCK -> // sold between the check and now
                    throw new ReplacementUnavailableException(replacement.sku(), quantity,
                            stockChecker.availability(replacement.sku(), quantity).map(ProductAvailability::stock).orElse(0));
            case UNAVAILABLE -> throw m1Unavailable("Replacement " + replacement.sku() + " could not be taken out of stock");
        }
        if (exchange.getInspection().isRestockable()
                && stockMover.restock(exchange.getProductId(), exchange.getReturnedSku(), quantity, reference) != StockMover.Result.DONE) {
            throw m1Unavailable("Returned item " + exchange.getReturnedSku() + " could not be put back in stock");
        }
    }

    /** Same value on every attempt. The creation time keeps it unique if M6's database is recreated and ids restart at 1. */
    private static String stockReference(ExchangeRequest exchange) {
        return "exchange-" + exchange.getId() + "-" + exchange.getCreatedAt().getEpochSecond();
    }

    private static DependencyUnavailableException m1Unavailable(String what) {
        return new DependencyUnavailableException(StockChecker.BREAKER,
                what + ": produits-service is unavailable, retry later");
    }

    private static void requireTransition(ExchangeRequest exchange, ExchangeStatus target) {
        ExchangeStatus current = exchange.getStatus();
        if (!current.canTransitionTo(target)) {
            throw new InvalidStateTransitionException(exchange.getId(), current, target);
        }
    }

    private static void transition(ExchangeRequest exchange, ExchangeStatus target) {
        requireTransition(exchange, target);
        exchange.setStatus(target);
    }

    private void decide(ExchangeRequest exchange, String decidedBy, String reason) {
        exchange.setDecidedBy(decidedBy.trim());
        exchange.setDecisionReason(reason);
        exchange.setDecidedAt(Instant.now(clock));
    }
}
