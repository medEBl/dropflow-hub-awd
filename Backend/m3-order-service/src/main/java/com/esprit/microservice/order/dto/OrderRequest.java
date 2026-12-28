package com.esprit.microservice.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.List;

// Corps de POST /api/orders (saisie manuelle)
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
