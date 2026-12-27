package com.dropflow.echangesservice.exception;

/** 409: the replacement is a product with several variants, and nobody said which one to ship. */
public class ReplacementSizeRequiredException extends RuntimeException {

    private final String productId;

    public ReplacementSizeRequiredException(String productId) {
        super("Replacement product " + productId + " exists in several sizes or colours: "
                + "reject this request and open a new one with the exact SKU as replacement");
        this.productId = productId;
    }

    public String getProductId() {
        return productId;
    }
}
