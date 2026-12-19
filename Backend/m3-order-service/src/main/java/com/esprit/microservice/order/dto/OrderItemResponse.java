package com.esprit.microservice.order.dto;

import java.math.BigDecimal;

public record OrderItemResponse(Long id, String productId, String variantSku, int quantity,
                                BigDecimal supplierPrice, BigDecimal sellingPrice) {
}
