package tn.esprit.autoloc.transactionservice.service;

import org.junit.jupiter.api.Test;
import tn.esprit.autoloc.transactionservice.exception.UntrustedDeliverySourceException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TrustedDeliverySourceTest {

    @Test
    void requiresConfiguredTokenAndRejectsMissingOrIncorrectValues() {
        TrustedDeliverySource unconfigured = new TrustedDeliverySource("");
        assertThrows(UntrustedDeliverySourceException.class, () -> unconfigured.requireTrusted("anything"));

        TrustedDeliverySource configured = new TrustedDeliverySource("expected-secret");
        assertThrows(UntrustedDeliverySourceException.class, () -> configured.requireTrusted(null));
        assertThrows(UntrustedDeliverySourceException.class, () -> configured.requireTrusted("incorrect"));
        assertDoesNotThrow(() -> configured.requireTrusted("expected-secret"));
    }
}
