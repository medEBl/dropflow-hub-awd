package com.dropflow.echangesservice.entity.enums;

/**
 * Result of the synchronous check on commandes-service (M3): is the order DELIVERED?
 * UNVERIFIED is the Resilience4j fallback value when M3 is unreachable (S6).
 */
public enum OrderVerification {
    VERIFIED,
    UNVERIFIED
}
