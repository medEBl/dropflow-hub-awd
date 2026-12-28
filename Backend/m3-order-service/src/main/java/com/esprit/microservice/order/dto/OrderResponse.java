package com.esprit.microservice.order.dto;

import com.esprit.microservice.order.enums.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderResponse(
        Long id,
        String externalId,
        String source,
        String merchantId,
        OrderStatus status,
        BigDecimal totalAmount,
        String assignedAgentId,
        String notes,
        Instant createdAt,
        CustomerResponse customer,
        List<OrderItemResponse> items,
        List<AttemptResponse> attempts,
        List<LineResponse> lines) {          // meme contenu que items, au format lu par M6
}
