
package tn.esprit.autoloc.transactionservice.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import tn.esprit.autoloc.transactionservice.dto.DeliverySettlementRequest;
import tn.esprit.autoloc.transactionservice.dto.SettlementResponse;
import tn.esprit.autoloc.transactionservice.dto.ApiErrorResponse;
import tn.esprit.autoloc.transactionservice.service.TransactionService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tn.esprit.autoloc.transactionservice.service.TrustedDeliverySource;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;



@RestController
@RequestMapping("/api/transactions")
@Tag(name = "Traitement de livraison", description = "Règlements déclenchés par le service de livraison.")
public class TransactionController {

    private final TransactionService transactionService;
    private final TrustedDeliverySource trustedDeliverySource;

    public TransactionController(
            TransactionService transactionService,
            TrustedDeliverySource trustedDeliverySource) {
        this.transactionService = transactionService;
        this.trustedDeliverySource = trustedDeliverySource;

    }

    @PostMapping("/settlements/delivered")
    @Operation(
            summary = "Régler une commande livrée depuis le flux interne",
            description = "Interne : exige X-Dropflow-Delivery-Token. Cette route ne doit pas être appelée "
                    + "avec un jeton utilisateur Keycloak ni exposée par le proxy web."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Settlement traité", content = @Content(schema = @Schema(implementation = SettlementResponse.class))),
            @ApiResponse(responseCode = "403", description = "Secret de livraison absent ou invalide", content = @Content(schema = @Schema(implementation = ApiErrorResponse.class)))
    })
    public ResponseEntity<SettlementResponse> processDeliveredOrder(
            @Parameter(description = "Secret de livraison de confiance, distinct du jeton utilisateur.")
            @RequestHeader(value = TrustedDeliverySource.TOKEN_HEADER, required = false) String deliveryToken,
            @RequestBody DeliverySettlementRequest request) {
        trustedDeliverySource.requireTrusted(deliveryToken);

        SettlementResponse response =
                transactionService.processDeliveredOrder(request);

        return ResponseEntity.ok(response);
    }
}
