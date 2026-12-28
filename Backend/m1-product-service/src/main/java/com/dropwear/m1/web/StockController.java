package com.dropwear.m1.web;

import java.net.URI;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.dropwear.m1.domain.StockMovement;
import com.dropwear.m1.domain.StockReservation;
import com.dropwear.m1.security.Actor;
import com.dropwear.m1.security.ActorResolver;
import com.dropwear.m1.service.DeductionService;
import com.dropwear.m1.service.ProductMapper;
import com.dropwear.m1.service.ReservationService;
import com.dropwear.m1.service.StockAdminService;
import com.dropwear.m1.web.dto.ProductDtos.PageResponse;
import com.dropwear.m1.web.dto.StockDtos.DeductRequest;
import com.dropwear.m1.web.dto.StockDtos.DeductResponse;
import com.dropwear.m1.web.dto.StockDtos.MovementResponse;
import com.dropwear.m1.web.dto.StockDtos.RestockRequest;
import com.dropwear.m1.web.dto.StockDtos.ReservationResponse;
import com.dropwear.m1.web.dto.StockDtos.ReserveRequest;
import com.dropwear.m1.web.dto.StockDtos.SetStockRequest;
import com.dropwear.m1.web.dto.StockDtos.StockResponse;

/**
 * Stock partagé et réservations par marchand (présentation, pages 22-24) :
 *
 * <pre>
 * POST   /api/products/{id}/reserve                  Verrouiller un quota marchand (M6, marchand)   201, 400, 403, 404, 409
 * PUT    /api/products/{id}/deduct                   Décrémenter le stock confirmé (M3)             200, 400, 404, 409
 * GET    /api/products/{id}/reservations/{rid}       Lire une réservation
 * DELETE /api/products/{id}/reservations/{rid}       Annuler une réservation (libère le reste)
 * PUT    /api/products/{id}/restock                  Réapprovisionner (fournisseur, M6 : réintégration)
 * PUT    /api/products/{id}/stock                    Corriger le stock physique (fournisseur)
 * GET    /api/products/{id}/movements                Journal des mouvements de stock
 * </pre>
 */
@Tag(name = "Stock et réservations")
@RestController
@RequestMapping("/api/products/{id}")
public class StockController {

    private final ReservationService reservationService;
    private final DeductionService deductionService;
    private final StockAdminService stockAdminService;
    private final ActorResolver actorResolver;

    public StockController(ReservationService reservationService, DeductionService deductionService,
                           StockAdminService stockAdminService, ActorResolver actorResolver) {
        this.reservationService = reservationService;
        this.deductionService = deductionService;
        this.stockAdminService = stockAdminService;
        this.actorResolver = actorResolver;
    }

    /** 201 Created avec {@code reservationId} et {@code status}. 409 si le stock disponible est insuffisant. */
    @Operation(summary = "Réserver du stock pour un marchand",
            description = "Verrouille `reservedQty` unités du stock partagé pour `durationHours` heures (48 h par défaut). "
                    + "Le stock disponible diminue, le stock physique ne change pas. Sans consommation, la réservation expire "
                    + "et le stock est restitué. Un `MERCHANT` réserve toujours pour lui-même : son `merchantId` vient du jeton "
                    + "(un autre `merchantId` dans le corps est refusé). `ADMIN` / `SERVICE` doivent fournir `merchantId`.\n\n"
                    + "Avec l'en-tête `Idempotency-Key`, un rejeu renvoie la même réservation en **200** "
                    + "(en-tête `Idempotent-Replay: true`) sans verrouiller le stock une seconde fois.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Réservation créée : `reservationId` et `status` = `ACTIVE`. En-tête `Location`."),
            @ApiResponse(responseCode = "200", description = "Rejeu d'un `Idempotency-Key` déjà traité : réservation d'origine, aucun nouveau verrouillage."),
            @ApiResponse(responseCode = "400", description = "Corps invalide (`VALIDATION_ERROR`), `MERCHANT_ID_REQUIRED`, `QUANTITY_TOO_LARGE`, `DURATION_TOO_LONG` ou `INVALID_IDEMPOTENCY_KEY`."),
            @ApiResponse(responseCode = "404", description = "Produit ou SKU inconnu (`PRODUCT_NOT_FOUND`, `SKU_NOT_FOUND`)."),
            @ApiResponse(responseCode = "409", description = "`INSUFFICIENT_STOCK` (le corps indique `requestedQty` et `availableStock`), `PRODUCT_NOT_ACTIVE`, `VARIANT_NOT_ACTIVE` ou `REQUEST_IN_PROGRESS`.")})
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(mediaType = "application/json", examples = @ExampleObject(
            name = "Réservation 24 h", summary = "Marchand : merchantId omis (pris du jeton)", value = """
            { "variantSku": "HOOD-BOXY-BLK-M", "reservedQty": 10, "durationHours": 24 }""")))
    @PostMapping("/reserve")
    @PreAuthorize("hasAnyRole('MERCHANT','ADMIN','SERVICE')")
    public ResponseEntity<ReservationResponse> reserve(
            Authentication authentication,
            @Parameter(description = "Identifiant du produit.", example = "prd_3f9c2a71b0e4") @PathVariable String id,
            @Parameter(description = "Clé choisie par le client (128 caractères max) pour rejouer sans risque une requête réseau échouée.",
                    example = "reserve-2026-11-12-0001")
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody ReserveRequest request) {
        Actor actor = actorResolver.resolve(authentication);
        ReservationService.ReservationResult result = reservationService.reserve(actor, id, request, idempotencyKey);
        ReservationResponse body = ProductMapper.toResponse(result.reservation());
        if (result.replayed()) {
            return ResponseEntity.ok().header("Idempotent-Replay", "true").body(body);
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .location(URI.create("/api/products/" + id + "/reservations/" + body.reservationId()))
                .body(body);
    }

    @Operation(summary = "Consulter une réservation",
            description = "Un `MERCHANT` ne lit que ses propres réservations ; un `SUPPLIER` celles de ses produits.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Réservation : statut, quantités réservée / consommée / libérée / restante, expiration."),
            @ApiResponse(responseCode = "404", description = "Réservation inconnue (`RESERVATION_NOT_FOUND`).")})
    @GetMapping("/reservations/{reservationId}")
    @PreAuthorize("hasAnyRole('MERCHANT','SUPPLIER','ADMIN','SERVICE')")
    public ReservationResponse getReservation(Authentication authentication, @Parameter(description = "Identifiant du produit.", example = "prd_3f9c2a71b0e4") @PathVariable String id,
                                              @Parameter(description = "Identifiant de la réservation.", example = "res_4613946ca2f5")
                                              @PathVariable String reservationId) {
        Actor actor = actorResolver.resolve(authentication);
        return ProductMapper.toResponse(reservationService.get(actor, id, reservationId));
    }

    @Operation(summary = "Annuler une réservation",
            description = "Libère la part non consommée : le stock disponible remonte, le stock physique ne change pas. "
                    + "Idempotent : annuler une réservation déjà annulée renvoie 200 sans effet.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Réservation annulée (`CANCELLED`) ; le reste du stock verrouillé est restitué."),
            @ApiResponse(responseCode = "404", description = "Réservation inconnue (`RESERVATION_NOT_FOUND`)."),
            @ApiResponse(responseCode = "409", description = "Réservation déjà entièrement consommée (`RESERVATION_CONSUMED`).")})
    @DeleteMapping("/reservations/{reservationId}")
    @PreAuthorize("hasAnyRole('MERCHANT','ADMIN','SERVICE')")
    public ReservationResponse cancelReservation(Authentication authentication, @Parameter(description = "Identifiant du produit.", example = "prd_3f9c2a71b0e4") @PathVariable String id,
                                                 @Parameter(description = "Identifiant de la réservation.", example = "res_4613946ca2f5")
                                                 @PathVariable String reservationId) {
        Actor actor = actorResolver.resolve(authentication);
        StockReservation cancelled = reservationService.cancel(actor, id, reservationId);
        return ProductMapper.toResponse(cancelled);
    }

    /** 200 OK ; 409 Conflict si le stock est insuffisant ou la réservation n'est plus utilisable ; rejeu idempotent. */
    @Operation(summary = "Déduire le stock d'une commande confirmée (M3)",
            description = "Décrémente définitivement le stock physique pour `orderId`. Source : la réservation indiquée "
                    + "(`reservationId`), sinon la plus ancienne réservation active du marchand, sinon le stock partagé disponible.\n\n"
                    + "**Idempotent par `orderId`** : rejouer la même déduction renvoie 200 avec `duplicate = true` et ne "
                    + "modifie plus le stock.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Stock déduit (ou rejeu : `duplicate = true`, aucune nouvelle déduction)."),
            @ApiResponse(responseCode = "400", description = "Corps invalide, `RESERVATION_MISMATCH` ou `RESERVATION_MERCHANT_MISMATCH`."),
            @ApiResponse(responseCode = "404", description = "Produit, SKU ou réservation inconnu."),
            @ApiResponse(responseCode = "409", description = "`INSUFFICIENT_STOCK`, `RESERVATION_NOT_ACTIVE`, `RESERVATION_EXPIRED`, "
                    + "`DEDUCTION_QUANTITY_MISMATCH` (même `orderId`, autre quantité), `DEDUCTION_IN_PROGRESS` ou `ORDER_ALREADY_REVERSED`.")})
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(mediaType = "application/json", examples = {
            @ExampleObject(name = "Depuis le stock partagé", summary = "Sans réservation : stock partagé disponible", value = """
            { "orderId": "ORD-2026-0501", "variantSku": "HOOD-BOXY-BLK-M", "quantity": 3 }"""),
            @ExampleObject(name = "Depuis une réservation", summary = "Consomme la réservation indiquée (remplacer reservationId par celui renvoyé par /reserve)", value = """
            { "orderId": "ORD-2026-0502", "variantSku": "HOOD-BOXY-BLK-M", "quantity": 3, "reservationId": "res_4613946ca2f5" }""")}))
    @PutMapping("/deduct")
    @PreAuthorize("hasAnyRole('ADMIN','SERVICE')")
    public DeductResponse deduct(Authentication authentication, @Parameter(description = "Identifiant du produit.", example = "prd_3f9c2a71b0e4") @PathVariable String id,
                                 @Valid @RequestBody DeductRequest request) {
        Actor actor = actorResolver.resolve(authentication);
        return deductionService.deduct(actor, id, request);
    }

    @Operation(summary = "Réapprovisionner (ajouter du stock physique)",
            description = "Ajoute `quantity` au stock physique et au stock disponible. Avec un `referenceId`, le "
                    + "réapprovisionnement est idempotent : le rejeu de la même référence n'ajoute rien.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Nouveaux niveaux de stock."),
            @ApiResponse(responseCode = "400", description = "Corps invalide (`VALIDATION_ERROR`)."),
            @ApiResponse(responseCode = "404", description = "Produit ou SKU inconnu."),
            @ApiResponse(responseCode = "409", description = "`REQUEST_IN_PROGRESS` ou `CONCURRENT_STOCK_UPDATE` : réessayer.")})
    @PutMapping("/restock")
    @PreAuthorize("hasAnyRole('SUPPLIER','ADMIN','SERVICE')")
    public StockResponse restock(Authentication authentication, @Parameter(description = "Identifiant du produit.", example = "prd_3f9c2a71b0e4") @PathVariable String id,
                                 @Valid @RequestBody RestockRequest request) {
        Actor actor = actorResolver.resolve(authentication);
        return stockAdminService.restock(actor, id, request);
    }

    @Operation(summary = "Corriger le stock physique (inventaire)",
            description = "Fixe le stock physique à une valeur absolue. Refusé si la valeur est inférieure au stock déjà réservé.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Nouveaux niveaux de stock."),
            @ApiResponse(responseCode = "400", description = "Corps invalide (`VALIDATION_ERROR`, `MALFORMED_REQUEST`) : `physicalStock` négatif ou `variantSku` absent."),
            @ApiResponse(responseCode = "404", description = "Produit ou SKU inconnu."),
            @ApiResponse(responseCode = "409", description = "`STOCK_BELOW_RESERVED` ou `CONCURRENT_STOCK_UPDATE`.")})
    @PutMapping("/stock")
    @PreAuthorize("hasAnyRole('SUPPLIER','ADMIN')")
    public StockResponse setStock(Authentication authentication, @Parameter(description = "Identifiant du produit.", example = "prd_3f9c2a71b0e4") @PathVariable String id,
                                  @Valid @RequestBody SetStockRequest request) {
        Actor actor = actorResolver.resolve(authentication);
        return stockAdminService.setPhysicalStock(actor, id, request);
    }

    @Operation(summary = "Journal des mouvements de stock (paginé)",
            description = "Historique des mouvements (réservation, libération, déduction, annulation de déduction, réapprovisionnement, correction), du plus récent au plus ancien.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Page de mouvements."),
            @ApiResponse(responseCode = "400", description = "Pagination invalide : `page` >= 0 et 1 <= `size` <= 100 (`INVALID_PAGINATION`)."),
            @ApiResponse(responseCode = "404", description = "Produit inconnu (`PRODUCT_NOT_FOUND`).")})
    @GetMapping("/movements")
    @PreAuthorize("hasAnyRole('SUPPLIER','ADMIN','SERVICE')")
    public PageResponse<MovementResponse> movements(Authentication authentication, @Parameter(description = "Identifiant du produit.", example = "prd_3f9c2a71b0e4") @PathVariable String id,
                                                    @Parameter(description = "Restreindre à une variante.", example = "HOOD-BOXY-BLK-M")
                                                    @RequestParam(required = false) String sku,
                                                    @Parameter(description = "Numéro de page, à partir de 0.", example = "0")
                                                    @RequestParam(defaultValue = "0") int page,
                                                    @Parameter(description = "Taille de page (1 à 100).", example = "20")
                                                    @RequestParam(defaultValue = "20") int size) {
        Actor actor = actorResolver.resolve(authentication);
        Page<StockMovement> result = stockAdminService.movements(actor, id, sku, page, size);
        return new PageResponse<>(result.getContent().stream().map(ProductMapper::toResponse).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }
}
