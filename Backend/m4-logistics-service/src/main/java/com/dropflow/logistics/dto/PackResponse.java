package com.dropflow.logistics.dto;

import com.dropflow.logistics.enums.ShipmentStatus;
import io.swagger.v3.oas.annotations.media.Schema;

/** Réponse 201 de l'emballage (slide 36 : { "trackingNumber": "TN-994812", "status": "PACKED" }). */
@Schema(description = "Colis emballé et bordereau généré")
public record PackResponse(
        @Schema(example = "88") Long parcelId,
        @Schema(example = "TN-994812") String trackingNumber,
        @Schema(example = "PACKED") ShipmentStatus status,
        @Schema(example = "Aramex Tunisie") String carrierName,
        @Schema(example = "/api/logistics/parcels/88/label") String labelUrl
) {
}
