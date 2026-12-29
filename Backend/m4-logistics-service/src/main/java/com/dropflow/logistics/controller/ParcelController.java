package com.dropflow.logistics.controller;

import com.dropflow.logistics.dto.*;
import com.dropflow.logistics.enums.ShipmentStatus;
import com.dropflow.logistics.service.LogisticsService;
import com.dropflow.logistics.service.RecipientService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/logistics/parcels")
@Tag(name = "Parcels", description = "Emballage, bordereau, expédition et livraison des colis")
public class ParcelController {

    private final LogisticsService logisticsService;
    private final RecipientService recipientService;

    public ParcelController(LogisticsService logisticsService, RecipientService recipientService) {
        this.logisticsService = logisticsService;
        this.recipientService = recipientService;
    }

    @GetMapping
    @Operation(summary = "Lister les colis", description = "Filtre de statut optionnel ; les plus récents d'abord.")
    @ApiResponse(responseCode = "200", description = "Liste des colis")
    public List<ShipmentResponse> findAll(@RequestParam(required = false) ShipmentStatus status) {
        return logisticsService.listParcels(status);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Suivre un colis")
    @ApiResponse(responseCode = "200", description = "Colis trouvé")
    @ApiResponse(responseCode = "404", description = "Colis introuvable",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ShipmentResponse findById(@Parameter(example = "88") @PathVariable Long id) {
        return logisticsService.getParcel(id);
    }

    @PostMapping("/{id}/pack")
    @Operation(summary = "Valider l'emballage et générer le bordereau",
            description = "Enregistre le contrôle qualité, le transporteur, le poids et attribue un trackingNumber unique.")
    @ApiResponse(responseCode = "201", description = "Colis emballé (PACKED)")
    @ApiResponse(responseCode = "400", description = "Données invalides",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Colis introuvable",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Colis pas encore collecté ou déjà emballé",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<PackResponse> pack(@Parameter(example = "88") @PathVariable Long id,
                                             @Valid @RequestBody PackRequest request) {
        PackResponse packed = logisticsService.pack(id, request);
        return ResponseEntity.created(URI.create("/api/logistics/parcels/" + id)).body(packed);
    }

    @PutMapping("/{id}/ship")
    @Operation(summary = "Remettre le colis au transporteur (IN_TRANSIT)")
    @ApiResponse(responseCode = "200", description = "Colis en transit")
    @ApiResponse(responseCode = "404", description = "Colis introuvable",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Colis non emballé ou déjà expédié",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ShipmentResponse ship(@Parameter(example = "88") @PathVariable Long id) {
        return logisticsService.ship(id);
    }

    @PutMapping("/{id}/deliver")
    @Operation(summary = "Valider la livraison et l'encaissement COD",
            description = "Publie PARCEL_DELIVERED vers M5. Corps optionnel (montant réellement encaissé).")
    @ApiResponse(responseCode = "200", description = "Colis livré (DELIVERED)")
    @ApiResponse(responseCode = "404", description = "Colis introuvable",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Colis pas en transit",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ShipmentResponse deliver(@Parameter(example = "88") @PathVariable Long id,
                                    @Valid @RequestBody(required = false) DeliverRequest request) {
        return logisticsService.deliver(id, request);
    }

    @PutMapping("/{id}/fail")
    @Operation(summary = "Signaler une livraison échouée (FAILED)")
    @ApiResponse(responseCode = "200", description = "Échec enregistré")
    @ApiResponse(responseCode = "400", description = "Motif manquant",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Colis introuvable",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Colis pas en transit",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ShipmentResponse fail(@Parameter(example = "88") @PathVariable Long id,
                                 @Valid @RequestBody FailRequest request) {
        return logisticsService.fail(id, request);
    }

    @GetMapping("/{id}/recipient")
    @Operation(summary = "Client à livrer (nom, téléphone, adresse)",
            description = "Appel synchrone de M4 vers M3 (OpenFeign, par le nom Eureka commandes-service). Rôles : LOGISTICS, ADMIN.")
    @ApiResponse(responseCode = "200", description = "Coordonnées du client", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Colis introuvable, ou commande inconnue de M3")
    @ApiResponse(responseCode = "503", description = "M3 ne répond pas, ou circuit ouvert")
    public RecipientResponse recipient(@Parameter(example = "88") @PathVariable Long id) {
        return recipientService.findRecipient(id);
    }

    @GetMapping(value = "/{id}/label", produces = "text/plain;charset=UTF-8")
    @Operation(summary = "Télécharger le bordereau d'expédition",
            description = "Avec l'adresse du client, lue chez M3. Si M3 ne répond pas, le bordereau est rendu sans l'adresse.")
    @ApiResponse(responseCode = "200", description = "Bordereau")
    @ApiResponse(responseCode = "404", description = "Colis introuvable")
    @ApiResponse(responseCode = "409", description = "Colis pas encore emballé")
    public String label(@Parameter(example = "88") @PathVariable Long id) {
        return recipientService.label(id);
    }
}
