package com.dropflow.m2.adapter;

import static com.dropflow.m2.adapter.JsonFields.decimal;
import static com.dropflow.m2.adapter.JsonFields.firstNonNull;
import static com.dropflow.m2.adapter.JsonFields.join;
import static com.dropflow.m2.adapter.JsonFields.text;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.dropflow.m2.domain.NormalizedOrder;
import com.dropflow.m2.domain.Platform;
import com.fasterxml.jackson.databind.JsonNode;

/** Webhook WooCommerce « order.created » : https://woocommerce.github.io/woocommerce-rest-api-docs/#webhooks */
@Component
public class WooCommerceAdapter implements PlatformAdapter {

    @Override
    public Platform platform() {
        return Platform.WOOCOMMERCE;
    }

    @Override
    public String signatureHeader() {
        return "X-WC-Webhook-Signature";
    }

    @Override
    public String externalOrderId(JsonNode payload) {
        return text(payload, "id");
    }

    @Override
    public NormalizedOrder normalize(JsonNode payload) {
        JsonNode billing = payload.get("billing");
        JsonNode shipping = payload.get("shipping");

        List<NormalizedOrder.Line> lines = new ArrayList<>();
        for (JsonNode item : payload.path("line_items")) {
            lines.add(new NormalizedOrder.Line(
                    text(item, "sku"), text(item, "name"), item.path("quantity").asInt(), decimal(item, "price")));
        }

        return new NormalizedOrder(
                externalOrderId(payload),
                firstNonNull(join(text(shipping, "first_name"), text(shipping, "last_name")),
                        join(text(billing, "first_name"), text(billing, "last_name"))),
                firstNonNull(text(shipping, "phone"), text(billing, "phone")),
                text(billing, "email"),
                firstNonNull(join(text(shipping, "address_1"), text(shipping, "address_2"), text(shipping, "postcode")),
                        join(text(billing, "address_1"), text(billing, "address_2"), text(billing, "postcode"))),
                firstNonNull(text(shipping, "city"), text(billing, "city")),
                text(payload, "currency"),
                decimal(payload, "total"),
                "cod".equalsIgnoreCase(text(payload, "payment_method")),
                lines);
    }
}
