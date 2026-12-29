package tn.esprit.autoloc.transactionservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Correction du compte qui reçoit le virement. Le montant ne change pas : il est déjà réservé.")
public record PayoutUpdateDTO(
        @Schema(example = "BANK_TRANSFER") @NotBlank @Size(max = 100) String paymentMethod,
        @Schema(example = "RIB 08 006 0123456789012 34") @NotBlank @Size(max = 255) String paymentDetails) {
}
