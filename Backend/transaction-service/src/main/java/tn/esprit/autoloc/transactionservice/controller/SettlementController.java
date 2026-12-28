package tn.esprit.autoloc.transactionservice.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tn.esprit.autoloc.transactionservice.dto.SettlementRequestDTO;
import tn.esprit.autoloc.transactionservice.dto.SettlementResponseDTO;
import tn.esprit.autoloc.transactionservice.dto.ApiErrorResponse;
import tn.esprit.autoloc.transactionservice.enums.SettlementStatus;
import tn.esprit.autoloc.transactionservice.service.SettlementService;
import tn.esprit.autoloc.transactionservice.service.TrustedDeliverySource;

@RestController
@RequestMapping("/api/settlements")
@Tag(name = "Settlements", description = "Consultation et traitement des règlements de commandes.")
public class SettlementController {

    private final SettlementService settlementService;
    private final TrustedDeliverySource trustedDeliverySource;

    public SettlementController(
            SettlementService settlementService,
            TrustedDeliverySource trustedDeliverySource) {
        this.settlementService = settlementService;
        this.trustedDeliverySource = trustedDeliverySource;
    }

    @PostMapping
    @Operation(
            summary = "Traiter un settlement",
            description = "Interne : exige X-Dropflow-Delivery-Token correspondant au secret de livraison configuré. "
                    + "Ne pas appeler avec un simple jeton utilisateur Keycloak."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Settlement traité", content = @Content(schema = @Schema(implementation = SettlementResponseDTO.class))),
            @ApiResponse(responseCode = "400", description = "Requête invalide", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "403", description = "Secret de livraison absent ou invalide", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "Settlement déjà traité ou conflit financier", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<SettlementResponseDTO> processSettlement(
            @Parameter(description = "Secret de livraison de confiance, distinct du jeton utilisateur.")
            @RequestHeader(value = TrustedDeliverySource.TOKEN_HEADER, required = false) String deliveryToken,
            @Valid @RequestBody SettlementRequestDTO request) {
        trustedDeliverySource.requireTrusted(deliveryToken);
        SettlementResponseDTO response = settlementService.processSettlement(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{orderId}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Consulter le statut d'un settlement")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Statut retourné"),
            @ApiResponse(responseCode = "400", description = "Identifiant de commande invalide"),
            @ApiResponse(responseCode = "404", description = "Settlement absent")
    })
    public ResponseEntity<SettlementStatus> getSettlementStatus(@Parameter(description = "Identifiant de commande") @PathVariable Long orderId) {
        if (orderId == null || orderId <= 0) {
            return ResponseEntity.badRequest().build();
        }

        return settlementService.checkSettlementStatus(orderId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{orderId}")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Consulter le settlement d'une commande")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Settlement retourné", content = @Content(schema = @Schema(implementation = SettlementResponseDTO.class))),
            @ApiResponse(responseCode = "404", description = "Settlement absent")
    })
    public ResponseEntity<SettlementResponseDTO> getSettlement(@Parameter(description = "Identifiant de commande") @PathVariable Long orderId) {
        return settlementService.findSettlement(orderId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
