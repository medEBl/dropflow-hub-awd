package com.dropflow.echangesservice.exception;

import com.dropflow.echangesservice.entity.enums.ExchangeStatus;

/** 409: once the returned item is inspected (or the request decided), the request can no longer be edited or deleted. */
public class ExchangeLockedException extends RuntimeException {

    public ExchangeLockedException(Long id, ExchangeStatus status) {
        super("Exchange request " + id + " is " + status
                + ": only a PENDING_VERIFICATION request can be edited or deleted");
    }
}
