package com.dropwear.m1.exception;

/** 409 : le stock partagé disponible (ou le quota de réservation) est insuffisant pour la quantité demandée. */
public class InsufficientStockException extends ConflictException {

    private final String variantSku;
    private final int requestedQty;
    private final int availableQty;

    public InsufficientStockException(String variantSku, int requestedQty, int availableQty) {
        super("INSUFFICIENT_STOCK", "Stock insuffisant pour le SKU " + variantSku
                + " : demandé " + requestedQty + ", disponible " + availableQty);
        this.variantSku = variantSku;
        this.requestedQty = requestedQty;
        this.availableQty = availableQty;
    }

    public String getVariantSku() {
        return variantSku;
    }

    public int getRequestedQty() {
        return requestedQty;
    }

    public int getAvailableQty() {
        return availableQty;
    }
}
