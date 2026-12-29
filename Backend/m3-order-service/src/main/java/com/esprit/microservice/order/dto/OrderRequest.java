package com.esprit.microservice.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.List;

// Corps de POST /api/orders (saisie manuelle)
// Exemple sans externalId : on peut cliquer plusieurs fois sur "Execute" dans Swagger sans erreur 409
@Schema(example = """
        {"merchantId": "mrc_007",
         "customer": {"fullName": "Amira Ben Ali", "phone": "+21620111222", "address": "12 rue de Marseille", "city": "Tunis"},
         "items": [{"productId": "prd_584460c6ec1d", "variantSku": "M3TEST-HOOD-BLK-M-3938", "quantity": 2,
                    "supplierPrice": 34.5, "sellingPrice": 59}]}""")
public record OrderRequest(
        String externalId,          // facultatif : genere si absent
        String source,              // facultatif : "MANUAL" par defaut
        @NotBlank String merchantId,
        @NotNull @Valid CustomerRequest customer,
        @NotEmpty @Valid List<OrderItemRequest> items,
        @DecimalMin("0.0") BigDecimal totalAmount) {   // facultatif : somme des items si absent

    // Meme demande, pour un autre marchand (celui du token, quand c'est un marchand qui cree)
    public OrderRequest withMerchantId(String newMerchantId) {
        return new OrderRequest(externalId, source, newMerchantId, customer, items, totalAmount);
    }
}
