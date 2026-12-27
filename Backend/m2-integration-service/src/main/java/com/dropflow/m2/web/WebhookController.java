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
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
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

    /** Exemple affiché dans Swagger (même commande que demo/shopify-order.json, sur une ligne). */
    private static final String SHOPIFY_EXAMPLE = "{\"id\":5847291038742,\"name\":\"#1042\",\"email\":\"amine.bensalah@example.com\","
            + "\"currency\":\"TND\",\"total_price\":\"117.000\",\"financial_status\":\"pending\","
            + "\"payment_gateway_names\":[\"Cash on Delivery (COD)\"],"
            + "\"customer\":{\"first_name\":\"Amine\",\"last_name\":\"Ben Salah\",\"phone\":\"+21622123456\"},"
            + "\"shipping_address\":{\"name\":\"Amine Ben Salah\",\"address1\":\"12 rue de Marseille\",\"city\":\"Tunis\","
            + "\"zip\":\"1000\",\"country\":\"Tunisia\",\"phone\":\"+21622123456\"},"
            + "\"line_items\":[{\"id\":1,\"sku\":\"DW-TSHIRT-NOIR-M\",\"title\":\"T-shirt DropWear noir - M\",\"quantity\":2,\"price\":\"29.000\"},"
            + "{\"id\":2,\"sku\":\"DW-HOODIE-GRIS-L\",\"title\":\"Hoodie DropWear gris - L\",\"quantity\":1,\"price\":\"59.000\"}]}";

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
    // En-têtes documentés pour Swagger uniquement : le service les lit lui-même (request::getHeader),
    // selon la plateforme de la boutique. Renseigner celui de la plateforme, laisser l'autre vide.
    @Parameter(in = ParameterIn.HEADER, name = "X-Shopify-Hmac-Sha256", required = false,
            description = "Boutique Shopify : HMAC-SHA256 du corps exact, en Base64, avec le webhookSecret de la boutique")
    @Parameter(in = ParameterIn.HEADER, name = "X-WC-Webhook-Signature", required = false,
            description = "Boutique WooCommerce : HMAC-SHA256 du corps exact, en Base64, avec le webhookSecret de la boutique")
    @PostMapping(path = "/{shopId}/orders", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<WebhookAckDto> receiveOrder(@PathVariable UUID shopId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "JSON de la commande, tel que la plateforme l'envoie (la signature porte sur ces octets exacts)",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, examples = @ExampleObject(name = "Commande Shopify",
                            value = SHOPIFY_EXAMPLE)))
            @RequestBody byte[] body,
            HttpServletRequest request) {
        WebhookService.Result result = webhookService.receive(shopId, body, request::getHeader);
        var raw = result.rawOrder();
        WebhookAckDto ack = new WebhookAckDto(raw.getId(), raw.getExternalOrderId(), raw.getStatus(), result.duplicate());
        return ResponseEntity.status(result.duplicate() ? HttpStatus.OK : HttpStatus.ACCEPTED).body(ack);
    }
}
