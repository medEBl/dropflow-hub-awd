package com.dropflow.logistics.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Client à livrer, lu chez M3 au moment de l'appel (M4 ne garde pas ses coordonnées)")
public record RecipientResponse(
        @Schema(example = "1042") Long orderId,
        @Schema(example = "Amira Ben Ali") String fullName,
        @Schema(example = "+21620111222") String phone,
        @Schema(example = "12 rue de Marseille") String address,
        @Schema(example = "Tunis") String city
) {
}
