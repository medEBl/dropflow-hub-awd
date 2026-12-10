package com.dropflow.logistics.controller;

import com.dropflow.logistics.dto.CollectRequest;
import com.dropflow.logistics.dto.PickupResponse;
import com.dropflow.logistics.enums.PickupStatus;
import com.dropflow.logistics.service.LogisticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/logistics/pickups")
@Tag(name = "Pickups", description = "Collectes chez le fournisseur")
public class PickupController {

    private final LogisticsService logisticsService;

    public PickupController(LogisticsService logisticsService) {
        this.logisticsService = logisticsService;
    }

    @GetMapping
    @Operation(summary = "Lister les collectes fournisseurs",
            description = "Par défaut : les collectes à faire (TO_COLLECT), les plus anciennes d'abord.")
    @ApiResponse(responseCode = "200", description = "Liste des collectes")
    public List<PickupResponse> findAll(
            @Parameter(description = "Filtre de statut", example = "TO_COLLECT")
            @RequestParam(defaultValue = "TO_COLLECT") PickupStatus status) {
        return logisticsService.listPickups(status);
    }

    @PutMapping("/{id}/collect")
    @Operation(summary = "Confirmer l'enlèvement chez le fournisseur",
            description = "Corps optionnel. productAvailable=false => colis en ANOMALY (produit indisponible).")
    @ApiResponse(responseCode = "200", description = "Collecte enregistrée")
    @ApiResponse(responseCode = "404", description = "Collecte introuvable",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Collecte déjà traitée",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public PickupResponse collect(@Parameter(example = "7") @PathVariable Long id,
                                  @Valid @RequestBody(required = false) CollectRequest request) {
        return logisticsService.collect(id, request);
    }
}
