package tn.esprit.autoloc.transactionservice.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tn.esprit.autoloc.transactionservice.dto.SettlementRequestDTO;
import tn.esprit.autoloc.transactionservice.dto.SettlementResponseDTO;
import tn.esprit.autoloc.transactionservice.enums.SettlementStatus;
import tn.esprit.autoloc.transactionservice.service.SettlementService;
import tn.esprit.autoloc.transactionservice.service.TrustedDeliverySource;

@RestController
@RequestMapping("/api/settlements")
public class SettlementController {

    private final SettlementService settlementService;
    private final TrustedDeliverySource trustedDeliverySource;

    public SettlementController(
            SettlementService settlementService,
            TrustedDeliverySource trustedDeliverySource) {
        this.settlementService = settlementService;
        this.trustedDeliverySource = trustedDeliverySource;
    }

    @PostMapping
    public ResponseEntity<SettlementResponseDTO> processSettlement(
            @RequestHeader(value = TrustedDeliverySource.TOKEN_HEADER, required = false) String deliveryToken,
            @Valid @RequestBody SettlementRequestDTO request) {
        trustedDeliverySource.requireTrusted(deliveryToken);
        SettlementResponseDTO response = settlementService.processSettlement(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{orderId}/status")
    public ResponseEntity<SettlementStatus> getSettlementStatus(@PathVariable Long orderId) {
        if (orderId == null || orderId <= 0) {
            return ResponseEntity.badRequest().build();
        }

        return settlementService.checkSettlementStatus(orderId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<SettlementResponseDTO> getSettlement(@PathVariable Long orderId) {
        return settlementService.findSettlement(orderId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
