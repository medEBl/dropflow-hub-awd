package tn.esprit.autoloc.transactionservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import tn.esprit.autoloc.transactionservice.enums.CommissionRuleType;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Règle de commission. rate : 0.10 = 10 %. validFrom : aujourd'hui par défaut.")
public record CommissionRuleDTO(
        @Schema(accessMode = Schema.AccessMode.READ_ONLY) Long id,
        @NotNull CommissionRuleType type,
        @NotNull @DecimalMin("0") @DecimalMax("1") @Digits(integer = 1, fraction = 4) BigDecimal rate,
        LocalDate validFrom) {
}
