package com.dropflow.logistics.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

/** Corps OPTIONNEL de PUT /parcels/{id}/deliver. Sans montant : on considère que le COD prévu a été encaissé. */
@Schema(description = "Confirmation de livraison et d'encaissement COD")
public record DeliverRequest(

        @Schema(description = "Montant réellement encaissé par le livreur", example = "129.00")
        @PositiveOrZero(message = "codCollected must be >= 0")
        BigDecimal codCollected
) {
}
