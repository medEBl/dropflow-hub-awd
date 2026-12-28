package com.esprit.microservice.order.dto;

import com.esprit.microservice.order.enums.CallOutcome;

import java.time.Instant;

public record AttemptResponse(Long id, String agentId, CallOutcome outcome, Instant attemptedAt) {
}
