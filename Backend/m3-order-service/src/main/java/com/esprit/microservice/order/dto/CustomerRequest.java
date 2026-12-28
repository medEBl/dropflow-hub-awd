package com.esprit.microservice.order.dto;

import jakarta.validation.constraints.NotBlank;

public record CustomerRequest(
        @NotBlank String fullName,
        @NotBlank String phone,
        @NotBlank String address,
        String city) {
}
