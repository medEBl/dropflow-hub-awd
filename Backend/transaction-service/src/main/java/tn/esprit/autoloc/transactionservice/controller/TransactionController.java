
package tn.esprit.autoloc.transactionservice.controller;

import tn.esprit.autoloc.transactionservice.dto.DeliverySettlementRequest;
import tn.esprit.autoloc.transactionservice.dto.SettlementResponse;
import tn.esprit.autoloc.transactionservice.service.TransactionService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tn.esprit.autoloc.transactionservice.service.TrustedDeliverySource;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;



@RestController
@RequestMapping("/api/transactions")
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
    public ResponseEntity<SettlementResponse> processDeliveredOrder(
            @RequestHeader(value = TrustedDeliverySource.TOKEN_HEADER, required = false) String deliveryToken,
            @RequestBody DeliverySettlementRequest request) {
        trustedDeliverySource.requireTrusted(deliveryToken);

        SettlementResponse response =
                transactionService.processDeliveredOrder(request);

        return ResponseEntity.ok(response);
    }
}
