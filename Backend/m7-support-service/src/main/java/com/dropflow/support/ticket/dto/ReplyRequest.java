package com.dropflow.support.ticket.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ReplyRequest(
        @Schema(example = "Target women aged 25-34 and show the price in the first 3 seconds.")
        @NotBlank @Size(max = 2000) String message) {
}
