package com.esprit.microservice.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

// Corps de PUT /api/orders/{id} : tout ce qu'on peut encore changer avant la confirmation.
// Le marchand, la source et le statut n'y sont pas : ils ne se modifient jamais par ici.
@Schema(example = """
        {"customer": {"fullName": "Amira Ben Ali", "phone": "+21620111222", "address": "7 avenue de Carthage", "city": "Tunis"},
         "items": [{"productId": "prd_584460c6ec1d", "variantSku": "M3TEST-HOOD-BLK-M-3938", "quantity": 3,
                    "supplierPrice": 34.5, "sellingPrice": 59}]}""")
public record UpdateOrderRequest(
        @NotNull @Valid CustomerRequest customer,
        @NotEmpty @Valid List<OrderItemRequest> items) {
}
