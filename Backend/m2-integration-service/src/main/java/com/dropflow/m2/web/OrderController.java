package com.dropflow.m2.web;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.dropflow.m2.service.OrderQueryService;
import com.dropflow.m2.web.dto.IntegrationDtos.LogDto;
import com.dropflow.m2.web.dto.IntegrationDtos.ReceivedOrderDetailDto;
import com.dropflow.m2.web.dto.IntegrationDtos.ReceivedOrderDto;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/integrations")
@Tag(name = "Commandes reçues", description = "Suivi des imports et journal d'intégration")
public class OrderController {

    private final OrderQueryService queryService;
    private final ObjectMapper objectMapper;

    public OrderController(OrderQueryService queryService, ObjectMapper objectMapper) {
        this.queryService = queryService;
        this.objectMapper = objectMapper;
    }

    @Operation(summary = "Détail d'une commande reçue", description = "Statut, commande normalisée et payload brut de la plateforme.")
    @ApiResponse(responseCode = "200", description = "Commande reçue", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Commande inconnue")
    @GetMapping("/orders/{rawOrderId}")
    public ReceivedOrderDetailDto order(@PathVariable UUID rawOrderId, Authentication authentication) throws IOException {
        OrderQueryService.OrderView view = queryService.order(rawOrderId, Caller.scope(authentication));
        return new ReceivedOrderDetailDto(ReceivedOrderDto.of(view), objectMapper.readTree(view.raw().getPayload()));
    }

    @Operation(summary = "Journal d'intégration (100 dernières entrées)",
            description = "Un e-commerçant voit ses boutiques ; un administrateur ou un conseiller les voit toutes.")
    @GetMapping("/logs")
    public List<LogDto> logs(Authentication authentication) {
        return queryService.logsOfMerchant(Caller.scope(authentication)).stream().map(LogDto::of).toList();
    }
}
