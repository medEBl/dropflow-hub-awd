package com.dropwear.m1.exception;

import org.springframework.http.HttpStatus;

public class NotFoundException extends ApiException {

    public NotFoundException(String code, String message) {
        super(HttpStatus.NOT_FOUND, code, message);
    }

    public static NotFoundException product(String productId) {
        return new NotFoundException("PRODUCT_NOT_FOUND", "Produit introuvable : " + productId);
    }

    public static NotFoundException sku(String sku) {
        return new NotFoundException("SKU_NOT_FOUND", "SKU introuvable : " + sku);
    }

    public static NotFoundException reservation(String reservationId) {
        return new NotFoundException("RESERVATION_NOT_FOUND", "Réservation introuvable : " + reservationId);
    }
}
