package com.dropflow.echangesservice.integration;

/** Result of checking an exchange against the M3 order. */
public enum OrderCheck {

    /** Order delivered and contains the product in at least the requested quantity. */
    VERIFIED("order is delivered and contains the product"),
    ORDER_NOT_FOUND("order does not exist"),
    NOT_DELIVERED("order is not delivered yet"),
    PRODUCT_NOT_IN_ORDER("product is not part of the order"),
    /** The order has this product, but not in the size or colour given as returned. */
    SKU_NOT_IN_ORDER("this size or colour (returnedSku) is not part of the order"),
    /** Several sizes of the product were ordered (or M3 did not store the size): only a human knows which one is back. */
    SKU_REQUIRED("the order does not tell which size or colour is returned, fill in returnedSku"),
    QUANTITY_EXCEEDED("quantity is larger than the quantity ordered"),
    /** commandes-service unreachable, failing or circuit open: the Resilience4j fallback. */
    UNAVAILABLE("commandes-service is unavailable");

    private final String description;

    OrderCheck(String description) {
        this.description = description;
    }

    public String description() {
        return description;
    }

    /** A definite "no" from M3 (as opposed to VERIFIED or "could not ask"). */
    public boolean isRejection() {
        return this != VERIFIED && this != UNAVAILABLE;
    }
}
