package com.dropflow.m2.web;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.dropflow.m2.adapter.PlatformAdapters;
import com.dropflow.m2.domain.RawOrderStatus;
import com.dropflow.m2.domain.Shop;
import com.dropflow.m2.service.OrderImportService;
import com.dropflow.m2.service.OrderQueryService;
import com.dropflow.m2.service.ShopService;
import com.dropflow.m2.web.dto.IntegrationDtos.ConnectShopRequest;
import com.dropflow.m2.web.dto.IntegrationDtos.LogDto;
import com.dropflow.m2.web.dto.IntegrationDtos.ReceivedOrderDto;
import com.dropflow.m2.web.dto.IntegrationDtos.ShopConnectedDto;
import com.dropflow.m2.web.dto.IntegrationDtos.ShopDto;
import com.dropflow.m2.web.dto.IntegrationDtos.ShopStatusRequest;
import com.dropflow.m2.web.dto.IntegrationDtos.SyncResultDto;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/integrations/shops")
@Tag(name = "Boutiques", description = "Connexion des boutiques, commandes reçues, synchronisation")
public class ShopController {

    private final ShopService shopService;
    private final OrderQueryService queryService;
    private final OrderImportService importService;
    private final PlatformAdapters adapters;
    private final String publicBaseUrl;

    public ShopController(ShopService shopService, OrderQueryService queryService, OrderImportService importService,
                          PlatformAdapters adapters, @Value("${dropflow.m2.public-base-url:http://localhost:8080}") String publicBaseUrl) {
        this.shopService = shopService;
        this.queryService = queryService;
        this.importService = importService;
        this.adapters = adapters;
        this.publicBaseUrl = publicBaseUrl;
    }

    @Operation(summary = "Connecter une boutique", description = "Renvoie l'URL du webhook et le secret de signature (montré une seule fois).")
    @ApiResponse(responseCode = "201", description = "Boutique connectée")
    @ApiResponse(responseCode = "400", description = "Champs invalides")
    @ApiResponse(responseCode = "409", description = "Domaine déjà connecté")
    @PostMapping
    public ResponseEntity<ShopConnectedDto> connect(@Valid @RequestBody ConnectShopRequest request, Authentication authentication) {
        Shop shop = shopService.connect(request.name(), request.platform(), request.domain(), merchantId(authentication));
        return ResponseEntity.created(URI.create("/api/integrations/shops/" + shop.getId()))
                .body(new ShopConnectedDto(toDto(shop), shop.getWebhookSecret()));
    }

    @Operation(summary = "Lister les boutiques", description = "Un e-commerçant voit ses boutiques ; un administrateur les voit toutes.")
    @GetMapping
    public List<ShopDto> list(Authentication authentication) {
        return shopService.list(isAdminOrAnonymous(authentication) ? null : merchantId(authentication))
                .stream().map(this::toDto).toList();
    }

    @Operation(summary = "Détail d'une boutique")
    @ApiResponse(responseCode = "200", description = "Boutique", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Boutique inconnue")
    @GetMapping("/{shopId}")
    public ShopDto get(@PathVariable UUID shopId) {
        return toDto(shopService.get(shopId));
    }

    @Operation(summary = "Activer ou désactiver une boutique", description = "Une boutique désactivée refuse ses webhooks (409).")
    @ApiResponse(responseCode = "200", description = "Boutique modifiée", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Champs invalides")
    @ApiResponse(responseCode = "404", description = "Boutique inconnue")
    @PatchMapping("/{shopId}")
    public ShopDto setActive(@PathVariable UUID shopId, @Valid @RequestBody ShopStatusRequest request) {
        return toDto(shopService.setActive(shopId, request.active()));
    }

    @Operation(summary = "Commandes reçues d'une boutique", description = "Filtre facultatif : RECEIVED, IMPORTED, REJECTED, QUARANTINED.")
    @ApiResponse(responseCode = "200", description = "Commandes reçues", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Boutique inconnue")
    @GetMapping("/{shopId}/orders")
    public List<ReceivedOrderDto> orders(@PathVariable UUID shopId, @RequestParam(required = false) RawOrderStatus status) {
        shopService.get(shopId);
        return queryService.ordersOfShop(shopId, status).stream().map(ReceivedOrderDto::of).toList();
    }

    @Operation(summary = "Synchroniser la boutique", description = "Rejoue les commandes en quarantaine (M1 était indisponible).")
    @ApiResponse(responseCode = "202", description = "Commandes renvoyées dans la file de traitement")
    @ApiResponse(responseCode = "404", description = "Boutique inconnue")
    @PostMapping("/{shopId}/sync")
    public ResponseEntity<SyncResultDto> sync(@PathVariable UUID shopId) {
        shopService.get(shopId);
        return ResponseEntity.accepted().body(new SyncResultDto(shopId, importService.replayQuarantined(shopId)));
    }

    @Operation(summary = "Journal d'intégration d'une boutique (100 dernières entrées)")
    @ApiResponse(responseCode = "200", description = "Entrées du journal", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Boutique inconnue")
    @GetMapping("/{shopId}/logs")
    public List<LogDto> logs(@PathVariable UUID shopId) {
        shopService.get(shopId);
        return queryService.logs(shopId).stream().map(LogDto::of).toList();
    }

    private ShopDto toDto(Shop shop) {
        return ShopDto.of(shop, publicBaseUrl + "/api/webhooks/" + shop.getId() + "/orders",
                adapters.forPlatform(shop.getPlatform()).signatureHeader());
    }

    /** Même règle que M1 (Actor) : claim merchant_id, sinon sub. C'est l'identifiant transmis à M3 dans l'événement. */
    static String merchantId(Authentication authentication) {
        if (!(authentication instanceof JwtAuthenticationToken jwt)) {
            return null;
        }
        String claim = jwt.getToken().getClaimAsString("merchant_id");
        return claim != null && !claim.isBlank() ? claim : jwt.getToken().getSubject();
    }

    private static boolean isAdminOrAnonymous(Authentication authentication) {
        return !(authentication instanceof JwtAuthenticationToken)
                || authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
    }
}
