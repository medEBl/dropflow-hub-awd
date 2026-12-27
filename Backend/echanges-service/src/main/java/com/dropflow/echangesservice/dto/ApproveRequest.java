package com.dropflow.echangesservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/** Body of PUT /api/exchanges/{id}/approve (decidedBy will come from the Keycloak token in S8). */
public record ApproveRequest(

        @Schema(description = "With a Keycloak token this is ignored and taken from the token (preferred_username); required only when security is disabled", example = "adm_01")
        @Size(max = 64)
        String decidedBy,

        @Schema(example = "Item intact, replacement approved")
        @Size(max = 500)
        String comment
) {

    public ApproveRequest withDecidedBy(String decidedBy) {
        return new ApproveRequest(decidedBy, comment);
    }
}
