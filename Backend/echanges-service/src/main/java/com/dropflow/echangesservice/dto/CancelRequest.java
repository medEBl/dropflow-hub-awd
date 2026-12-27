package com.dropflow.echangesservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/** Body of PUT /api/exchanges/{id}/cancel (only before inspection). */
public record CancelRequest(

        @Schema(description = "With a Keycloak token this is ignored and taken from the token (preferred_username); required only when security is disabled", example = "mrc_007")
        @Size(max = 64)
        String cancelledBy,

        @Schema(example = "Customer decided to keep the item")
        @Size(max = 500)
        String reason
) {

    public CancelRequest withCancelledBy(String cancelledBy) {
        return new CancelRequest(cancelledBy, reason);
    }
}
