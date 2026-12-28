package com.dropflow.m2.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class WebhookSignatureTest {

    private static final byte[] BODY = "{\"id\":1}".getBytes(StandardCharsets.UTF_8);

    @Test
    void signsLikeShopifyAndWooCommerce() {
        // Valeur de référence : printf '{"id":1}' | openssl dgst -sha256 -hmac secret -binary | base64
        assertThat(WebhookSignature.sign(BODY, "secret")).isEqualTo("A971iWIMgT8Zj9A9eWfikrFj7wQ16/Qwcc4OlRl2PLc=");
    }

    @Test
    void acceptsTheRightSignature() {
        assertThat(WebhookSignature.isValid(BODY, "secret", WebhookSignature.sign(BODY, "secret"))).isTrue();
    }

    @Test
    void rejectsWrongSecretTamperedBodyOrMissingHeader() {
        String signature = WebhookSignature.sign(BODY, "secret");
        assertThat(WebhookSignature.isValid(BODY, "autre-secret", signature)).isFalse();
        assertThat(WebhookSignature.isValid("{\"id\":2}".getBytes(StandardCharsets.UTF_8), "secret", signature)).isFalse();
        assertThat(WebhookSignature.isValid(BODY, "secret", null)).isFalse();
        assertThat(WebhookSignature.isValid(BODY, "secret", " ")).isFalse();
    }
}
