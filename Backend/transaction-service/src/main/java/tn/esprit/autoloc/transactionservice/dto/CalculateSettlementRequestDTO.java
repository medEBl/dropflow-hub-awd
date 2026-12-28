package tn.esprit.autoloc.transactionservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

@Schema(description = "Commande livrée à répartir. Les parts sont calculées par M5 (M3 et M1), jamais fournies par l'appelant.")
public record CalculateSettlementRequestDTO(
        @NotNull @Positive @Schema(example = "1042") Long orderId,
        @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 10, fraction = 3)
        @Schema(example = "129.00") BigDecimal codCollected) {
}
