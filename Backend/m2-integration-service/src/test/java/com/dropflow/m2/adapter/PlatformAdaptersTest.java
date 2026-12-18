package com.dropflow.m2.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import com.dropflow.m2.domain.NormalizedOrder;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Les deux plateformes, deux formats différents, une seule forme normalisée. */
class PlatformAdaptersTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void normalizesAShopifyOrder() throws IOException {
        NormalizedOrder order = new ShopifyAdapter().normalize(mapper.readTree(Path.of("demo/shopify-order.json").toFile()));

        assertThat(order.externalOrderId()).isEqualTo("5847291038742");
        assertThat(order.customerName()).isEqualTo("Amine Ben Salah");
        assertThat(order.customerPhone()).isEqualTo("+21622123456");
        assertThat(order.shippingCity()).isEqualTo("Tunis");
        assertThat(order.totalAmount()).isEqualByComparingTo(new BigDecimal("117"));
        assertThat(order.cashOnDelivery()).isTrue();
        assertThat(order.lines()).extracting(NormalizedOrder.Line::sku, NormalizedOrder.Line::quantity)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("DW-TSHIRT-NOIR-M", 2),
                        org.assertj.core.groups.Tuple.tuple("DW-HOODIE-GRIS-L", 1));
    }

    @Test
    void normalizesAWooCommerceOrderAndFallsBackToBillingPhone() throws IOException {
        NormalizedOrder order = new WooCommerceAdapter().normalize(mapper.readTree(Path.of("demo/woocommerce-order.json").toFile()));

        assertThat(order.externalOrderId()).isEqualTo("7315");
        assertThat(order.customerName()).isEqualTo("Sarra Trabelsi");
        assertThat(order.customerPhone()).isEqualTo("+21698765432");   // shipping.phone vide → billing.phone
        assertThat(order.customerEmail()).isEqualTo("sarra.trabelsi@example.com");
        assertThat(order.shippingCity()).isEqualTo("Sousse");
        assertThat(order.cashOnDelivery()).isTrue();
        assertThat(order.lines()).hasSize(2);
        assertThat(order.lines().get(1).unitPrice()).isEqualByComparingTo(new BigDecimal("25"));
    }

    @Test
    void eachPlatformHasItsOwnSignatureHeader() {
        assertThat(new ShopifyAdapter().signatureHeader()).isEqualTo("X-Shopify-Hmac-Sha256");
        assertThat(new WooCommerceAdapter().signatureHeader()).isEqualTo("X-WC-Webhook-Signature");
    }
}
