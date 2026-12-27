package com.dropwear.m1.web.dto;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.dropwear.m1.domain.MovementType;

/** Contrats REST du stock et des réservations. */
public final class StockDtos {

    private StockDtos() {
    }

    /** Corps de {@code POST /api/products/{id}/reserve} (présentation, page 24). */
    public record ReserveRequest(
            /** Obligatoire pour ADMIN / SERVICE ; pour un MERCHANT il est dérivé du jeton (et doit lui correspondre s'il est fourni). */
            @Schema(description = "Obligatoire pour ADMIN / SERVICE. Pour un MERCHANT : omis (dérivé du jeton) ou égal à son identité, sinon 403.")
            @Size(max = 100) String merchantId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "SKU de la variante à réserver (insensible à la casse).", example = "HOOD-BOXY-BLK-M")
            @NotBlank @Size(max = 64) String variantSku,
            @Schema(description = "Quantité à verrouiller (>= 1).", example = "10")
            @NotNull @Min(value = 1, message = "reservedQty doit être >= 1") @Max(value = 1_000_000) Integer reservedQty,
            /** Durée de verrouillage en heures ; défaut configurable (48 h). */
            @Schema(description = "Durée du verrouillage en heures ; 48 par défaut.", example = "24")
            @Min(value = 1, message = "durationHours doit être >= 1") @Max(value = 8760) Integer durationHours) {
    }

    /** Réponse : {@code reservationId} et {@code status} (contrat) + détails de la réservation. */
    public record ReservationResponse(
            @Schema(example = "res_4613946ca2f5")
            String reservationId,
            @Schema(description = "Cycle de vie de la réservation.", allowableValues = {"ACTIVE", "CONSUMED", "CANCELLED", "EXPIRED"}, example = "ACTIVE")
            String status,
            String productId,
            String variantSku,
            String merchantId,
            int reservedQty,
            int consumedQty,
            int releasedQty,
            int remainingQty,
            Instant createdAt,
            Instant expiresAt) {
    }

    /** Corps de {@code PUT /api/products/{id}/deduct} (appelé par M3 après confirmation d'une commande). */
    public record DeductRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "Commande M3 à l'origine de la déduction : clé d'idempotence.", example = "ORD-2026-0501")
            @NotBlank @Size(max = 100) String orderId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "HOOD-BOXY-BLK-M")
            @NotBlank @Size(max = 64) String variantSku,
            @Schema(description = "Quantité à déduire (>= 1).", example = "3")
            @NotNull @Min(value = 1, message = "quantity doit être >= 1") @Max(value = 1_000_000) Integer quantity,
            /** Réservation à consommer ; sinon la plus ancienne réservation active du marchand, sinon le stock partagé. */
            @Schema(description = "Réservation à consommer. Sinon : la plus ancienne réservation active du marchand, puis le stock partagé.",
                    example = "res_4613946ca2f5")
            @Size(max = 100) String reservationId,
            @Schema(description = "Marchand de la commande, pour retrouver sa réservation quand `reservationId` est absent.")
            @Size(max = 100) String merchantId) {
    }

    public record DeductResponse(
            String productId,
            String variantSku,
            String orderId,
            int quantity,
            /** RESERVATION ou SHARED_STOCK. */
            @Schema(description = "D'où vient le stock déduit.", allowableValues = {"RESERVATION", "SHARED_STOCK"})
            String source,
            String reservationId,
            /** true si cette commande avait déjà été déduite (rejeu idempotent : aucune nouvelle déduction). */
            boolean duplicate,
            int physicalStock,
            int reservedStock,
            int availableStock) {
    }

    public record RestockRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "HOOD-BOXY-BLK-M")
            @NotBlank @Size(max = 64) String variantSku,
            @Schema(description = "Unités à ajouter (>= 1).", example = "50")
            @NotNull @Min(value = 1) @Max(value = 10_000_000) Integer quantity,
            /** Référence métier (ex. identifiant de retour M6) : rend le réapprovisionnement idempotent. */
            @Schema(description = "Référence métier (ex. retour M6) : rejouer la même référence n'ajoute rien.", example = "RET-2026-0042")
            @Size(max = 100) String referenceId) {
    }

    public record SetStockRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "HOOD-BOXY-BLK-M")
            @NotBlank @Size(max = 64) String variantSku,
            @Schema(description = "Nouveau stock physique absolu (>= stock déjà réservé).", example = "120")
            @NotNull @Min(0) @Max(10_000_000) Integer physicalStock) {
    }

    public record StockResponse(
            String productId,
            String variantSku,
            int physicalStock,
            int reservedStock,
            int availableStock,
            int lowStockThreshold,
            boolean duplicate) {
    }

    public record MovementResponse(
            String id,
            String productId,
            String variantSku,
            MovementType type,
            int quantity,
            String reservationId,
            String referenceId,
            String merchantId,
            String actor,
            Instant createdAt) {
    }
}
