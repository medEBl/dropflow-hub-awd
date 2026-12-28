package com.dropflow.m2.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** L'identifiant du marchand doit être le même que dans M1 : claim merchant_id, sinon sub. */
class ShopControllerMerchantIdTest {

    private static Jwt.Builder jwt() {
        return Jwt.withTokenValue("token").header("alg", "none").subject("sub-1");
    }

    @Test
    void usesTheMerchantIdClaim() {
        assertThat(ShopController.merchantId(new JwtAuthenticationToken(jwt().claim("merchant_id", "mrc_1").build())))
                .isEqualTo("mrc_1");
    }

    @Test
    void fallsBackToTheSubject() {
        assertThat(ShopController.merchantId(new JwtAuthenticationToken(jwt().build()))).isEqualTo("sub-1");
    }

    @Test
    void isNullWithoutAuthentication() {
        assertThat(ShopController.merchantId(null)).isNull();
    }
}
