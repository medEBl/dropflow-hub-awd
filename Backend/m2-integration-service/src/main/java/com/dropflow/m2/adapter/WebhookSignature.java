package com.dropflow.m2.adapter;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Signature des webhooks : Base64(HMAC-SHA256(corps brut, secret de la boutique)), comme Shopify et WooCommerce.
 * Les webhooks ne portent pas de JWT : c'est cette signature qui prouve qu'ils viennent bien de la boutique.
 */
public final class WebhookSignature {

    private WebhookSignature() {
    }

    public static String sign(byte[] body, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getEncoder().encodeToString(mac.doFinal(body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 indisponible", e);
        }
    }

    /** Comparaison en temps constant : ne laisse pas deviner la signature par mesure du temps de réponse. */
    public static boolean isValid(byte[] body, String secret, String receivedSignature) {
        if (receivedSignature == null || receivedSignature.isBlank()) {
            return false;
        }
        byte[] expected = sign(body, secret).getBytes(StandardCharsets.UTF_8);
        byte[] received = receivedSignature.trim().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, received);
    }
}
