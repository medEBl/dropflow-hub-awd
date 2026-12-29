package com.esprit.microservice.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record CustomerRequest(
        @NotBlank @Schema(example = "Amira Ben Ali") String fullName,
        @NotBlank @Schema(example = "+21620111222") String phone,
        @NotBlank @Schema(example = "12 rue de Marseille") String address,
        @Schema(example = "Tunis") String city) {
}
