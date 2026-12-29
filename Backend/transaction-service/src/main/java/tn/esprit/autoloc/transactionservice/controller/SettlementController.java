package tn.esprit.autoloc.transactionservice.controller;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ResponseStatus;
import tn.esprit.autoloc.transactionservice.dto.CalculateSettlementRequestDTO;
import tn.esprit.autoloc.transactionservice.security.WalletAccess;
import tn.esprit.autoloc.transactionservice.service.DeliveredOrderService;
import java.time.LocalDateTime;
import java.util.List;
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
import tn.esprit.autoloc.transactionservice.exception.ResourceNotFoundException;
import tn.esprit.autoloc.transactionservice.service.SettlementService;
import tn.esprit.autoloc.transactionservice.service.TrustedDeliverySource;

@RestController
@RequestMapping("/api/settlements")
@Tag(name = "Settlements", description = "Consultation et traitement des règlements de commandes.")
public class SettlementController {

    private final SettlementService settlementService;
    private final TrustedDeliverySource trustedDeliverySource;
    private final DeliveredOrderService deliveredOrderService;
    private final WalletAccess walletAccess;

    public SettlementController(
            SettlementService settlementService,
            TrustedDeliverySource trustedDeliverySource,
            DeliveredOrderService deliveredOrderService,
            WalletAccess walletAccess) {
        this.settlementService = settlementService;
        this.trustedDeliverySource = trustedDeliverySource;
        this.deliveredOrderService = deliveredOrderService;
        this.walletAccess = walletAccess;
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

    @PostMapping("/calculate")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Calculer la répartition d'une commande livrée",
            description = "Même calcul que l'événement PARCEL_DELIVERED : commande lue dans M3, prix fournisseur dans M1.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Répartition enregistrée et wallets crédités"),
            @ApiResponse(responseCode = "404", description = "Commande inconnue de M3"),
            @ApiResponse(responseCode = "409", description = "Commande déjà réglée ou non livrable"),
            @ApiResponse(responseCode = "503", description = "M1 ou M3 indisponible")
    })
    public SettlementResponseDTO calculate(@Valid @RequestBody CalculateSettlementRequestDTO request) {
        return deliveredOrderService.settle(request.orderId(), request.codCollected(), LocalDateTime.now());
    }

    @GetMapping("/merchant/{merchantId}")
    @PreAuthorize("hasAnyRole('MERCHANT','ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Historique comptable détaillé d'un marchand")
    public List<SettlementResponseDTO> merchantSettlements(@PathVariable String merchantId, Authentication authentication) {
        walletAccess.requireMerchant(authentication, merchantId);
        return settlementService.findByMerchant(merchantId);
    }

    @GetMapping("/{orderId}/status")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Consulter le statut d'un settlement")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Statut retourné"),
            @ApiResponse(responseCode = "400", description = "Identifiant de commande invalide"),
            @ApiResponse(responseCode = "404", description = "Settlement absent")
    })
    public ResponseEntity<SettlementStatus> getSettlementStatus(@Parameter(description = "Identifiant de commande") @PathVariable Long orderId) {
        if (orderId == null || orderId <= 0) {
            throw new IllegalArgumentException("Order ID must be positive");
        }

        return settlementService.checkSettlementStatus(orderId)
                .map(ResponseEntity::ok)
                .orElseThrow(() -> noSettlement(orderId));
    }

    @GetMapping("/{orderId}")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_AGENT')")
    @SecurityRequirement(name = "keycloakBearer")
    @Operation(summary = "Consulter le settlement d'une commande")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Settlement retourné", content = @Content(schema = @Schema(implementation = SettlementResponseDTO.class))),
            @ApiResponse(responseCode = "404", description = "Settlement absent")
    })
    public ResponseEntity<SettlementResponseDTO> getSettlement(@Parameter(description = "Identifiant de commande") @PathVariable Long orderId) {
        return settlementService.findSettlement(orderId)
                .map(ResponseEntity::ok)
                .orElseThrow(() -> noSettlement(orderId));
    }

    private static ResourceNotFoundException noSettlement(Long orderId) {
        return new ResourceNotFoundException("No settlement for order " + orderId);
    }
}
