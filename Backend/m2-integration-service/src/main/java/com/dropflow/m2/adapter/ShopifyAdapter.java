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

/** Webhook Shopify « orders/create » : https://shopify.dev/docs/api/admin-rest/latest/resources/webhook */
@Component
public class ShopifyAdapter implements PlatformAdapter {

    @Override
    public Platform platform() {
        return Platform.SHOPIFY;
    }

    @Override
    public String signatureHeader() {
        return "X-Shopify-Hmac-Sha256";
    }

    @Override
    public String externalOrderId(JsonNode payload) {
        return text(payload, "id");
    }

    @Override
    public NormalizedOrder normalize(JsonNode payload) {
        JsonNode customer = payload.get("customer");
        JsonNode shipping = payload.get("shipping_address");

        List<NormalizedOrder.Line> lines = new ArrayList<>();
        for (JsonNode item : payload.path("line_items")) {
            lines.add(new NormalizedOrder.Line(
                    text(item, "sku"), text(item, "title"), item.path("quantity").asInt(), decimal(item, "price")));
        }

        boolean cod = false;
        for (JsonNode gateway : payload.path("payment_gateway_names")) {
            String name = gateway.asText().toLowerCase();
            cod |= name.contains("cash on delivery") || name.contains("cod");
        }

        return new NormalizedOrder(
                externalOrderId(payload),
                firstNonNull(text(shipping, "name"), join(text(customer, "first_name"), text(customer, "last_name"))),
                firstNonNull(text(shipping, "phone"), text(customer, "phone"), text(payload, "phone")),
                firstNonNull(text(payload, "email"), text(customer, "email")),
                join(text(shipping, "address1"), text(shipping, "address2"), text(shipping, "zip")),
                text(shipping, "city"),
                text(payload, "currency"),
                decimal(payload, "total_price"),
                cod,
                lines);
    }
}
