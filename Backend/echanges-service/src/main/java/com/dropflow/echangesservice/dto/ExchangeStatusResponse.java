package com.dropflow.echangesservice.dto;

import com.dropflow.echangesservice.entity.enums.ExchangeStatus;

/** Short answer of the state-changing endpoints, e.g. {"exchangeId":19,"status":"INSPECTED"}. */
public record ExchangeStatusResponse(Long exchangeId, ExchangeStatus status) {
}
