package com.esprit.microservice.order.dto;

import com.esprit.microservice.order.enums.OrderStatus;

import java.time.Instant;

public record HistoryResponse(OrderStatus fromStatus, OrderStatus toStatus, String changedBy, Instant changedAt) {
}
