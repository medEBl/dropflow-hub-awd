package com.dropflow.logistics.dto;

import com.dropflow.logistics.enums.ShipmentStatus;
import com.dropflow.logistics.enums.ShipmentType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;

@Schema(description = "Colis (parcel) et son suivi")
public record ShipmentResponse(
        @Schema(example = "88") Long id,
        @Schema(example = "1042") Long orderId,
        @Schema(description = "Renseigné pour un colis de remplacement") Long exchangeId,
        @Schema(example = "ORDER") ShipmentType type,
        @Schema(example = "merch_42") String merchantId,
        @Schema(example = "prd_901") String productId,
        @Schema(description = "SKU à expédier (variantSku de M3, replacementSku de M6)", example = "TSHIRT-L") String sku,
        @Schema(description = "Quantité à expédier (échange M6)", example = "1") Integer quantity,
        @Schema(example = "IN_TRANSIT") ShipmentStatus status,
        @Schema(example = "TN-994812") String trackingNumber,
        @Schema(example = "Aramex Tunisie") String carrierName,
        @Schema(example = "450") Integer packageWeightGrams,
        @Schema(example = "129.00") BigDecimal codAmount,
        @Schema(example = "129.00") BigDecimal codCollected,
        String failureReason,
        Instant createdAt,
        Instant packedAt,
        Instant shippedAt,
        Instant deliveredAt
) {
}
