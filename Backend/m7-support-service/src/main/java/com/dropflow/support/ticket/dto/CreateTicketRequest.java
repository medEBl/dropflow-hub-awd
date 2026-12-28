package com.dropflow.support.ticket.dto;

import com.dropflow.support.ticket.AdPlatform;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateTicketRequest(
        @Schema(description = "Ignored for a merchant (taken from the token); required for an admin", example = "mrc_007")
        @Size(max = 64) String merchantId,
        @Schema(example = "TIKTOK") @NotNull AdPlatform platform,
        @Schema(example = "Few sales despite many clicks") @NotBlank @Size(max = 120) String subject,
        @Schema(example = "My TikTok ad gets 2000 clicks a day but only 3 orders. What should I change?")
        @NotBlank @Size(max = 2000) String message,
        @Schema(description = "Daily budget in TND, optional", example = "50")
        @DecimalMin("0") @Digits(integer = 9, fraction = 3) BigDecimal dailyBudget) {
}
