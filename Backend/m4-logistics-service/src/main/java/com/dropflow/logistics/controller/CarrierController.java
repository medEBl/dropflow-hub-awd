package com.dropflow.logistics.controller;

import com.dropflow.logistics.dto.CarrierRequest;
import com.dropflow.logistics.dto.CarrierResponse;
import com.dropflow.logistics.service.CarrierService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/logistics/carriers")
@Tag(name = "Carriers", description = "Transporteurs proposés à l'emballage (CRUD). Rôles : LOGISTICS, ADMIN")
public class CarrierController {

    private final CarrierService carrierService;

    public CarrierController(CarrierService carrierService) {
        this.carrierService = carrierService;
    }

    @GetMapping
    @Operation(summary = "Lister les transporteurs", description = "Par ordre alphabétique.")
    @ApiResponse(responseCode = "200", description = "Liste des transporteurs", useReturnTypeSchema = true)
    public List<CarrierResponse> findAll() {
        return carrierService.findAll();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulter un transporteur")
    @ApiResponse(responseCode = "200", description = "Transporteur trouvé", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Transporteur introuvable")
    public CarrierResponse findById(@Parameter(example = "1") @PathVariable Long id) {
        return carrierService.findById(id);
    }

    @PostMapping
    @Operation(summary = "Ajouter un transporteur")
    @ApiResponse(responseCode = "201", description = "Transporteur créé", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Nom manquant ou trop long")
    @ApiResponse(responseCode = "409", description = "Nom déjà utilisé")
    public ResponseEntity<CarrierResponse> create(@Valid @RequestBody CarrierRequest request) {
        CarrierResponse created = carrierService.create(request);
        return ResponseEntity.created(URI.create("/api/logistics/carriers/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Modifier un transporteur")
    @ApiResponse(responseCode = "200", description = "Transporteur modifié", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Nom manquant ou trop long")
    @ApiResponse(responseCode = "404", description = "Transporteur introuvable")
    @ApiResponse(responseCode = "409", description = "Nom déjà utilisé")
    public CarrierResponse update(@Parameter(example = "1") @PathVariable Long id,
                                  @Valid @RequestBody CarrierRequest request) {
        return carrierService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Supprimer un transporteur", description = "Refusé s'il est déjà utilisé par un colis.")
    @ApiResponse(responseCode = "204", description = "Transporteur supprimé")
    @ApiResponse(responseCode = "404", description = "Transporteur introuvable")
    @ApiResponse(responseCode = "409", description = "Transporteur utilisé par un colis")
    public void delete(@Parameter(example = "1") @PathVariable Long id) {
        carrierService.delete(id);
    }
}
