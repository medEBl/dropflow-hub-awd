package com.dropflow.support.notification;

/** Who receives a notification: one merchant, one supplier, or everybody who has a role. Stored as plain text. */
public final class Recipient {

    public static String merchant(String merchantId) {
        return "MERCHANT:" + merchantId;
    }

    public static String supplier(String supplierId) {
        return "SUPPLIER:" + supplierId;
    }

    public static String role(String role) {
        return "ROLE:" + role;
    }

    private Recipient() {
    }
}
