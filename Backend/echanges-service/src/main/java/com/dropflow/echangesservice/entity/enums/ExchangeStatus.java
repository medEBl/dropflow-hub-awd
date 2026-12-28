package com.dropflow.echangesservice.entity.enums;

import java.util.EnumSet;
import java.util.Set;

/**
 * Lifecycle of an exchange request.
 *
 * <pre>
 * PENDING_VERIFICATION ──inspect──► INSPECTED ──approve──► APPROVED
 *        │  │                          │
 *        │  └──────reject──────► REJECTED ◄──reject──┘
 *        └──cancel──► CANCELLED
 * </pre>
 *
 * APPROVED, REJECTED and CANCELLED are final.
 */
public enum ExchangeStatus {

    /** Request opened; returned item awaited / not yet inspected. */
    PENDING_VERIFICATION,
    /** A logistics agent recorded the inspection report. */
    INSPECTED,
    /** Admin approved: a replacement parcel will be shipped (EXCHANGE_APPROVED). */
    APPROVED,
    /** Admin rejected (e.g. item damaged by the customer). */
    REJECTED,
    /** Merchant cancelled the request before inspection. */
    CANCELLED;

    public Set<ExchangeStatus> allowedNext() {
        return switch (this) {
            case PENDING_VERIFICATION -> EnumSet.of(INSPECTED, REJECTED, CANCELLED);
            case INSPECTED -> EnumSet.of(APPROVED, REJECTED);
            case APPROVED, REJECTED, CANCELLED -> EnumSet.noneOf(ExchangeStatus.class);
        };
    }

    public boolean canTransitionTo(ExchangeStatus target) {
        return allowedNext().contains(target);
    }

    public boolean isFinal() {
        return allowedNext().isEmpty();
    }

    /** Statuses that still block opening a new request for the same order line. */
    public static Set<ExchangeStatus> openStatuses() {
        return EnumSet.of(PENDING_VERIFICATION, INSPECTED);
    }
}
