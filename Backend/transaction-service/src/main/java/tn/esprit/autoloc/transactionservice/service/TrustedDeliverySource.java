package tn.esprit.autoloc.transactionservice.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tn.esprit.autoloc.transactionservice.exception.UntrustedDeliverySourceException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class TrustedDeliverySource {

    public static final String TOKEN_HEADER = "X-Dropflow-Delivery-Token";

    private final String configuredToken;

    public TrustedDeliverySource(@Value("${dropflow.delivery.api-token:}") String configuredToken) {
        this.configuredToken = configuredToken;
    }

    public void requireTrusted(String suppliedToken) {
        if (configuredToken.isBlank()
                || suppliedToken == null
                || !MessageDigest.isEqual(
                        configuredToken.getBytes(StandardCharsets.UTF_8),
                        suppliedToken.getBytes(StandardCharsets.UTF_8))) {
            throw new UntrustedDeliverySourceException();
        }
    }
}
