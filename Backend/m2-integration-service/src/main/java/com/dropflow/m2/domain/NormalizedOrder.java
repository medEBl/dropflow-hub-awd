package com.dropflow.m2.domain;

import java.math.BigDecimal;
import java.util.List;

/** Résultat de la normalisation d'un payload de plateforme (produit par un PlatformAdapter). */
public record NormalizedOrder(
        String externalOrderId,
        String customerName,
        String customerPhone,
        String customerEmail,
        String shippingAddress,
        String shippingCity,
        String currency,
        BigDecimal totalAmount,
        boolean cashOnDelivery,
        List<Line> lines) {

    public record Line(String sku, String title, int quantity, BigDecimal unitPrice) {
    }
}
