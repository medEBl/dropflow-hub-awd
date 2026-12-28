package com.dropflow.echangesservice.exception;

/** 409: an open exchange request already exists for this order line. */
public class DuplicateExchangeException extends RuntimeException {

    public DuplicateExchangeException(String orderId, String productId) {
        super("An open exchange request already exists for order " + orderId + " and product " + productId);
    }
}
