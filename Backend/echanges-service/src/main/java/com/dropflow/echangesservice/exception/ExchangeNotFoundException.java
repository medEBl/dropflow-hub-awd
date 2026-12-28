package com.dropflow.echangesservice.exception;

/** 404: no exchange request with this id. */
public class ExchangeNotFoundException extends RuntimeException {

    private final Long exchangeId;

    public ExchangeNotFoundException(Long exchangeId) {
        super("Exchange request " + exchangeId + " not found");
        this.exchangeId = exchangeId;
    }

    public Long getExchangeId() {
        return exchangeId;
    }
}
