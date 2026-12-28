package com.dropflow.echangesservice.exception;

import com.dropflow.echangesservice.integration.OrderCheck;
import org.springframework.http.HttpStatus;

/**
 * M3 says the exchange is not legitimate (order missing, not delivered, product not in it...).
 * 400 when creating (bad input), 409 when approving (the request can no longer be approved).
 */
public class OrderNotEligibleException extends RuntimeException {

    private final String orderId;
    private final String productId;
    private final OrderCheck check;
    private final HttpStatus status;

    public OrderNotEligibleException(String orderId, String productId, OrderCheck check, HttpStatus status) {
        super("Order " + orderId + " / product " + productId + " is not eligible for an exchange: " + check.description());
        this.orderId = orderId;
        this.productId = productId;
        this.check = check;
        this.status = status;
    }

    public String getOrderId() {
        return orderId;
    }

    public String getProductId() {
        return productId;
    }

    public OrderCheck getCheck() {
        return check;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
