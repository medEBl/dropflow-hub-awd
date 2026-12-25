package com.dropflow.echangesservice.integration;

/**
 * What M3's order says about an exchange.
 *
 * @param returnedSku the exact variant the customer sends back; set only when {@code check} is VERIFIED
 */
public record OrderAnswer(OrderCheck check, String returnedSku) {

    static OrderAnswer refused(OrderCheck check) {
        return new OrderAnswer(check, null);
    }
}
