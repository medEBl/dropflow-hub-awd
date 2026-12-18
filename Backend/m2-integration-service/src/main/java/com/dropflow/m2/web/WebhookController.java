package com.dropflow.m2.web;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.dropflow.m2.service.WebhookService;
import com.dropflow.m2.web.dto.IntegrationDtos.WebhookAckDto;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Point d'entrée appelé par les plateformes (Shopify, WooCommerce). Public au niveau de la Gateway :
 * l'authentification est la signature HMAC de chaque requête, pas un JWT.
 */
@RestController
@RequestMapping("/api/webhooks")
@Tag(name = "Webhooks", description = "Réception des commandes envoyées par les boutiques")
public class WebhookController {

    private final WebhookService webhookService;

    public WebhookController(WebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @Operation(summary = "Recevoir une commande d'une boutique",
            description = "Corps : le JSON envoyé par la plateforme, signé en HMAC-SHA256 (Base64) avec le secret de la boutique "
                    + "dans X-Shopify-Hmac-Sha256 (Shopify) ou X-WC-Webhook-Signature (WooCommerce).")
    @ApiResponse(responseCode = "202", description = "Webhook accepté, import en cours (asynchrone)")
    @ApiResponse(responseCode = "200", description = "Webhook déjà reçu (idempotence), rien n'est refait")
    @ApiResponse(responseCode = "400", description = "JSON invalide ou sans identifiant de commande")
    @ApiResponse(responseCode = "401", description = "Signature absente ou invalide")
    @ApiResponse(responseCode = "404", description = "Boutique inconnue")
    @ApiResponse(responseCode = "409", description = "Boutique désactivée")
    @PostMapping(path = "/{shopId}/orders", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<WebhookAckDto> receiveOrder(@PathVariable UUID shopId, @RequestBody byte[] body,
                                                      HttpServletRequest request) {
        WebhookService.Result result = webhookService.receive(shopId, body, request::getHeader);
        var raw = result.rawOrder();
        WebhookAckDto ack = new WebhookAckDto(raw.getId(), raw.getExternalOrderId(), raw.getStatus(), result.duplicate());
        return ResponseEntity.status(result.duplicate() ? HttpStatus.OK : HttpStatus.ACCEPTED).body(ack);
    }
}
