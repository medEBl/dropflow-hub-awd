package com.dropflow.echangesservice.entity.enums;

/**
 * Physical condition of the returned item, as observed by the logistics agent.
 * "INTACT" in the design covers both INTACT_SEALED and INTACT_OPENED.
 */
public enum ItemCondition {
    INTACT_SEALED,
    INTACT_OPENED,
    DEFECTIVE,
    DAMAGED_IN_TRANSIT,
    DAMAGED_BY_CUSTOMER,
    MISSING_PARTS;

    /** Only an intact item may be put back in stock (M1). */
    public boolean isIntact() {
        return this == INTACT_SEALED || this == INTACT_OPENED;
    }
}
