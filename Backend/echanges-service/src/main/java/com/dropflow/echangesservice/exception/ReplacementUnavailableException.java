package com.dropflow.echangesservice.exception;

/** 409: M1 reports not enough stock of the replacement product to approve the exchange. */
public class ReplacementUnavailableException extends RuntimeException {

    private final String productId;
    private final int requested;
    private final int stock;

    public ReplacementUnavailableException(String productId, int requested, int stock) {
        super("Replacement product " + productId + " is not available (requested " + requested + ", in stock " + stock + ")");
        this.productId = productId;
        this.requested = requested;
        this.stock = stock;
    }

    public String getProductId() {
        return productId;
    }

    public int getRequested() {
        return requested;
    }

    public int getStock() {
        return stock;
    }
}
