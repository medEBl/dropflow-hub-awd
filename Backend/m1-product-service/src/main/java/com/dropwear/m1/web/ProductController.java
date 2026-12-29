package com.dropwear.m1.web;

import java.math.BigDecimal;
import java.net.URI;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.dropwear.m1.domain.Product;
import com.dropwear.m1.domain.ProductStatus;
import com.dropwear.m1.domain.ProductVariant;
import com.dropwear.m1.exception.NotFoundException;
import com.dropwear.m1.security.Actor;
import com.dropwear.m1.security.ActorResolver;
import com.dropwear.m1.service.ProductMapper;
import com.dropwear.m1.service.ProductService;
import com.dropwear.m1.web.dto.ProductDtos.CreateProductRequest;
import com.dropwear.m1.web.dto.ProductDtos.PageResponse;
import com.dropwear.m1.web.dto.ProductDtos.ProductResponse;
import com.dropwear.m1.web.dto.ProductDtos.ProductStatusRequest;
import com.dropwear.m1.web.dto.ProductDtos.SkuLookupResponse;
import com.dropwear.m1.web.dto.ProductDtos.UpdateProductRequest;
import com.dropwear.m1.web.dto.ProductDtos.UpdateVariantRequest;
import com.dropwear.m1.web.dto.ProductDtos.VariantRequest;

/**
 * Catalogue B2B (M1) — contrats de la présentation (page 23) accessibles via l'API Gateway sous {@code /api/products}.
 *
 * <pre>
 * POST /api/products              Publier un produit (fournisseur)      201, 400
 * GET  /api/products              Lister le catalogue actif             200
 * GET  /api/products/{id}         Fiche produit &amp; prix de gros          200, 404
 * GET  /api/products/sku/{sku}    Vérification de SKU (M2)              200, 404
 * </pre>
 * Le stock (réservation, déduction…) est dans {@link StockController}.
 */
@Tag(name = "Produits")
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private static final String READERS = "hasAnyRole('SUPPLIER','MERCHANT','ADMIN','SERVICE')";
    private static final String MANAGERS = "hasAnyRole('SUPPLIER','ADMIN')";

    private final ProductService productService;
    private final ActorResolver actorResolver;

    public ProductController(ProductService productService, ActorResolver actorResolver) {
        this.productService = productService;
        this.actorResolver = actorResolver;
    }

    @Operation(summary = "Publier un produit",
            description = "Crée un produit et ses variantes (SKU, prix de gros, stock initial). Un `SUPPLIER` publie pour lui-même "
                    + "(`supplierId` pris du jeton) ; un `ADMIN` doit fournir `supplierId`. `publish=false` crée un brouillon.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Produit créé ; en-tête `Location` vers `/api/products/{id}`."),
            @ApiResponse(responseCode = "400", description = "Corps invalide : `VALIDATION_ERROR` (détail dans `errors`), `MALFORMED_REQUEST` (JSON illisible), "
                    + "`DUPLICATE_SKU_IN_REQUEST` (même SKU deux fois dans la requête) ou `SUPPLIER_ID_REQUIRED` pour un ADMIN."),
            @ApiResponse(responseCode = "409", description = "SKU déjà utilisé par un autre produit (`SKU_ALREADY_EXISTS`).")})
    @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(mediaType = "application/json", examples = @ExampleObject(
            name = "Hoodie avec une variante", summary = "Publication par un SUPPLIER (supplierId pris du jeton)", value = """
            {
              "name": "Hoodie Boxy",
              "description": "Hoodie coton épais, coupe oversize.",
              "brand": "Dropwear",
              "category": "HOODIE",
              "variants": [
                { "sku": "HOOD-BOXY-BLK-M", "attributes": { "size": "M", "color": "Black" },
                  "wholesalePrice": 34.500, "initialStock": 100, "lowStockThreshold": 10 }
              ]
            }""")))
    @PostMapping
    @PreAuthorize(MANAGERS)
    public ResponseEntity<ProductResponse> publish(Authentication authentication, @Valid @RequestBody CreateProductRequest request) {
        Actor actor = actorResolver.resolve(authentication);
        Product product = productService.create(actor, request);
        return ResponseEntity.created(URI.create("/api/products/" + product.getId()))
                .body(ProductMapper.toResponse(product, actor));
    }

    @Operation(summary = "Lister le catalogue (paginé, filtrable)",
            description = "Par défaut seuls les produits `ACTIVE` sont listés. Les autres statuts (`DRAFT`, `ARCHIVED`) ne sont "
                    + "consultables que par leur fournisseur (en filtrant sur son propre `supplierId`), un `ADMIN` ou un `SERVICE`. "
                    + "Le stock physique et réservé n'est renvoyé qu'à ces mêmes acteurs.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Page de produits."),
            @ApiResponse(responseCode = "400", description = "Pagination ou fourchette de prix invalide (`INVALID_PAGINATION`, `INVALID_PRICE_RANGE`).")})
    @GetMapping
    @PreAuthorize(READERS)
    public PageResponse<ProductResponse> list(
            Authentication authentication,
            @Parameter(description = "Numéro de page, à partir de 0.", example = "0") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Taille de page (1 à 100).", example = "20") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Recherche texte (insensible à la casse) sur le nom, la marque et le SKU.", example = "hoodie") @RequestParam(required = false) String q,
            @Parameter(description = "Filtre par fournisseur.") @RequestParam(required = false) String supplierId,
            @Parameter(description = "Catégorie exacte.", example = "HOODIE") @RequestParam(required = false) String category,
            @Parameter(description = "Statut. Autre que `ACTIVE` : réservé au fournisseur propriétaire (avec son `supplierId`), à l'ADMIN et au SERVICE, sinon 403 (`FORBIDDEN`).") @RequestParam(required = false) ProductStatus status,
            @Parameter(description = "Prix de gros minimum d'une variante.", example = "10.00") @RequestParam(required = false) BigDecimal minPrice,
            @Parameter(description = "Prix de gros maximum d'une variante.", example = "50.00") @RequestParam(required = false) BigDecimal maxPrice,
            @Parameter(description = "`true` : au moins une variante avec du stock disponible.") @RequestParam(required = false) Boolean inStock) {
        Actor actor = actorResolver.resolve(authentication);
        PageResponse<Product> result = productService.list(actor,
                new ProductService.Filters(q, supplierId, category, status, minPrice, maxPrice, inStock), page, size);
        return new PageResponse<>(result.content().stream().map(p -> ProductMapper.toResponse(p, actor)).toList(),
                result.page(), result.size(), result.totalElements(), result.totalPages());
    }

    @Operation(summary = "Vérifier un SKU (appelé par M2)",
            description = "Retourne le produit, le prix de gros et le stock disponible d'une variante. La recherche est insensible à la casse.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "SKU connu."),
            @ApiResponse(responseCode = "404", description = "SKU inconnu (`SKU_NOT_FOUND`).")})
    @GetMapping("/sku/{sku}")
    @PreAuthorize(READERS)
    public SkuLookupResponse bySku(Authentication authentication,
                                   @Parameter(description = "SKU de la variante.", example = "HOOD-BOXY-BLK-M") @PathVariable String sku) {
        Actor actor = actorResolver.resolve(authentication);
        Product product = productService.getBySku(actor, sku);
        ProductVariant variant = product.findVariant(ProductService.normalizeSku(sku))
                .orElseThrow(() -> NotFoundException.sku(sku));
        return ProductMapper.toSkuLookup(product, variant);
    }

    @Operation(summary = "Fiche produit et prix de gros",
            description = "`physicalStock` et `reservedStock` ne sont renvoyés qu'au fournisseur propriétaire, à l'`ADMIN` et aux `SERVICE`.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Produit trouvé."),
            @ApiResponse(responseCode = "404", description = "Produit inconnu, ou non visible pour ce rôle (`PRODUCT_NOT_FOUND`).")})
    @GetMapping("/{id}")
    @PreAuthorize(READERS)
    public ProductResponse get(Authentication authentication, @PathVariable String id) {
        Actor actor = actorResolver.resolve(authentication);
        return ProductMapper.toResponse(productService.get(actor, id), actor);
    }

    @Operation(summary = "Modifier les informations d'un produit",
            description = "Met à jour nom, description, marque, catégorie et attributs. Les champs absents ne sont pas modifiés.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Produit mis à jour."),
            @ApiResponse(responseCode = "400", description = "Corps invalide (`VALIDATION_ERROR`)."),
            @ApiResponse(responseCode = "404", description = "Produit inconnu (`PRODUCT_NOT_FOUND`).")})
    @PutMapping("/{id}")
    @PreAuthorize(MANAGERS)
    public ProductResponse update(Authentication authentication, @PathVariable String id,
                                  @Valid @RequestBody UpdateProductRequest request) {
        Actor actor = actorResolver.resolve(authentication);
        return ProductMapper.toResponse(productService.update(actor, id, request), actor);
    }

    @Operation(summary = "Changer le statut (publier, archiver…)",
            description = "Statuts : `DRAFT`, `ACTIVE`, `ARCHIVED`. Un produit qui n'est plus `ACTIVE` disparaît du catalogue des marchands "
                    + "et ne peut plus être réservé (`PRODUCT_NOT_ACTIVE`). Repasser à `ACTIVE` réévalue l'alerte de stock bas.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Statut modifié."),
            @ApiResponse(responseCode = "400", description = "Statut absent ou inconnu (`VALIDATION_ERROR`, `MALFORMED_REQUEST`)."),
            @ApiResponse(responseCode = "404", description = "Produit inconnu (`PRODUCT_NOT_FOUND`).")})
    @PatchMapping("/{id}/status")
    @PreAuthorize(MANAGERS)
    public ProductResponse changeStatus(Authentication authentication, @PathVariable String id,
                                        @Valid @RequestBody ProductStatusRequest request) {
        Actor actor = actorResolver.resolve(authentication);
        return ProductMapper.toResponse(productService.changeStatus(actor, id, request.status()), actor);
    }

    @Operation(summary = "Supprimer un produit",
            description = "Suppression définitive d'un brouillon ou d'un produit archivé que rien n'utilise. Le journal des mouvements est conservé.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Produit supprimé."),
            @ApiResponse(responseCode = "404", description = "Produit inconnu (`PRODUCT_NOT_FOUND`)."),
            @ApiResponse(responseCode = "409", description = "Suppression refusée : `PRODUCT_STILL_ACTIVE`, `PRODUCT_HAS_RESERVATIONS` ou `PRODUCT_HAS_ORDERS`.")})
    @DeleteMapping("/{id}")
    @PreAuthorize(MANAGERS)
    public ResponseEntity<Void> delete(Authentication authentication, @PathVariable String id) {
        productService.delete(actorResolver.resolve(authentication), id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Ajouter une variante (SKU)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Variante ajoutée ; le produit complet est renvoyé."),
            @ApiResponse(responseCode = "400", description = "Corps invalide (`VALIDATION_ERROR`)."),
            @ApiResponse(responseCode = "404", description = "Produit inconnu (`PRODUCT_NOT_FOUND`)."),
            @ApiResponse(responseCode = "409", description = "SKU déjà utilisé (`SKU_ALREADY_EXISTS`).")})
    @PostMapping("/{id}/variants")
    @PreAuthorize(MANAGERS)
    public ResponseEntity<ProductResponse> addVariant(Authentication authentication, @PathVariable String id,
                                                      @Valid @RequestBody VariantRequest request) {
        Actor actor = actorResolver.resolve(authentication);
        Product product = productService.addVariant(actor, id, request);
        return ResponseEntity.created(URI.create("/api/products/" + id)).body(ProductMapper.toResponse(product, actor));
    }

    @Operation(summary = "Modifier une variante (prix de gros, seuil de stock bas, activation)")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Variante mise à jour."),
            @ApiResponse(responseCode = "400", description = "Corps invalide (`VALIDATION_ERROR`)."),
            @ApiResponse(responseCode = "404", description = "Produit ou SKU inconnu (`PRODUCT_NOT_FOUND`, `SKU_NOT_FOUND`).")})
    @PutMapping("/{id}/variants/{sku}")
    @PreAuthorize(MANAGERS)
    public ProductResponse updateVariant(Authentication authentication, @PathVariable String id, @PathVariable String sku,
                                         @Valid @RequestBody UpdateVariantRequest request) {
        Actor actor = actorResolver.resolve(authentication);
        return ProductMapper.toResponse(productService.updateVariant(actor, id, sku, request), actor);
    }
}
