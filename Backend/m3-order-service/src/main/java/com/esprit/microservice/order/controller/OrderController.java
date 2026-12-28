package com.esprit.microservice.order.controller;

import com.esprit.microservice.order.dto.CallRequest;
import com.esprit.microservice.order.dto.CancelRequest;
import com.esprit.microservice.order.dto.CloseRequest;
import com.esprit.microservice.order.dto.ConfirmRequest;
import com.esprit.microservice.order.dto.HistoryResponse;
import com.esprit.microservice.order.dto.OrderRequest;
import com.esprit.microservice.order.dto.OrderResponse;
import com.esprit.microservice.order.enums.OrderStatus;
import com.esprit.microservice.order.security.CurrentUser;
import com.esprit.microservice.order.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/orders")
@Tag(name = "Commandes", description = "Gestion des commandes et du call center (M3)")
public class OrderController {

    private final OrderService orderService;
    private final CurrentUser currentUser;   // l'agent qui agit = l'utilisateur du token Keycloak

    public OrderController(OrderService orderService, CurrentUser currentUser) {
        this.orderService = orderService;
        this.currentUser = currentUser;
    }

    // Un marchand cree toujours pour lui-meme : le merchantId du corps est remplace par celui de son token
    @Operation(summary = "Saisir une commande manuelle")
    @PostMapping
    public ResponseEntity<OrderResponse> create(@Valid @RequestBody OrderRequest request) {
        String merchantId = currentUser.merchantScope().orElse(request.merchantId());
        return ResponseEntity.status(HttpStatus.CREATED).body(orderService.create(request.withMerchantId(merchantId)));
    }

    // Declare AVANT /{id} par lisibilite ; Spring prefere de toute facon le chemin litteral "/queue"
    @Operation(summary = "Prendre la prochaine commande a appeler (204 si la file est vide)")
    @GetMapping("/queue")
    public ResponseEntity<OrderResponse> nextInQueue(@RequestParam(required = false) String agentId) {
        return orderService.takeNextFromQueue(currentUser.actor(agentId))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @Operation(summary = "Lister les commandes (filtres facultatifs : status, merchantId)")
    @GetMapping
    public List<OrderResponse> findAll(@RequestParam(required = false) OrderStatus status,
                                       @RequestParam(required = false) String merchantId) {
        return orderService.findAll(status, currentUser.merchantScope().orElse(merchantId));
    }

    @Operation(summary = "Consulter une commande")
    @GetMapping("/{id}")
    public OrderResponse getById(@PathVariable Long id) {
        return orderService.getById(id, currentUser.merchantScope());
    }

    @Operation(summary = "Historique des statuts d'une commande")
    @GetMapping("/{id}/history")
    public List<HistoryResponse> getHistory(@PathVariable Long id) {
        return orderService.getHistory(id, currentUser.merchantScope());
    }

    @Operation(summary = "Tracer une tentative d'appel")
    @PostMapping("/{id}/calls")
    public ResponseEntity<OrderResponse> registerCall(@PathVariable Long id,
                                                      @Valid @RequestBody CallRequest request) {
        CallRequest call = new CallRequest(currentUser.actor(request.agentId()), request.outcome());
        return ResponseEntity.status(HttpStatus.CREATED).body(orderService.registerCall(id, call));
    }

    @Operation(summary = "Confirmer une commande et deduire le stock chez M1 (409 stock insuffisant, 503 M1 indisponible)")
    @PutMapping("/{id}/confirm")
    public OrderResponse confirm(@PathVariable Long id, @Valid @RequestBody ConfirmRequest request) {
        return orderService.confirm(id, new ConfirmRequest(
                currentUser.actor(request.agentId()), request.verifiedAddress(), request.notes()));
    }

    @Operation(summary = "Annuler une commande (apres 3 appels sans reponse ou refus du client)")
    @PutMapping("/{id}/cancel")
    public OrderResponse cancel(@PathVariable Long id, @Valid @RequestBody CancelRequest request) {
        return orderService.cancel(id, new CancelRequest(currentUser.actor(request.agentId()), request.reason()));
    }

    @Operation(summary = "Cloturer une commande livree (CONFIRMED -> CLOSED)")
    @PutMapping("/{id}/close")
    public OrderResponse close(@PathVariable Long id, @Valid @RequestBody CloseRequest request) {
        return orderService.close(id, new CloseRequest(currentUser.actor(request.agentId())));
    }
}
