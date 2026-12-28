package com.dropflow.echangesservice.exception;

import com.dropflow.echangesservice.entity.enums.ExchangeStatus;

/** 409: the requested action is not allowed from the request's current status. */
public class InvalidStateTransitionException extends RuntimeException {

    private final Long exchangeId;
    private final ExchangeStatus currentStatus;
    private final ExchangeStatus targetStatus;

    public InvalidStateTransitionException(Long exchangeId, ExchangeStatus currentStatus, ExchangeStatus targetStatus) {
        super("Exchange request " + exchangeId + " is " + currentStatus + " and cannot move to " + targetStatus
                + (currentStatus.isFinal() ? " (final status)" : "; allowed: " + currentStatus.allowedNext()));
        this.exchangeId = exchangeId;
        this.currentStatus = currentStatus;
        this.targetStatus = targetStatus;
    }

    public Long getExchangeId() {
        return exchangeId;
    }

    public ExchangeStatus getCurrentStatus() {
        return currentStatus;
    }

    public ExchangeStatus getTargetStatus() {
        return targetStatus;
    }
}
