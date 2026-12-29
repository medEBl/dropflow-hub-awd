package com.esprit.microservice.order.controller;

import com.esprit.microservice.order.dto.CallRequest;
import com.esprit.microservice.order.dto.CancelRequest;
import com.esprit.microservice.order.dto.CloseRequest;
import com.esprit.microservice.order.dto.ConfirmRequest;
import com.esprit.microservice.order.dto.HistoryResponse;
import com.esprit.microservice.order.dto.OrderRequest;
import com.esprit.microservice.order.dto.OrderResponse;
import com.esprit.microservice.order.dto.UpdateOrderRequest;
import com.esprit.microservice.order.enums.OrderStatus;
import com.esprit.microservice.order.security.CurrentUser;
import com.esprit.microservice.order.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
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
    @Operation(summary = "Saisir une commande manuelle",
            description = "Roles : MERCHANT, AGENT, ADMIN. Un marchand cree toujours pour lui-meme.")
    @ApiResponse(responseCode = "201", description = "Commande creee, a appeler (PENDING_CALL)", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Champ manquant ou invalide")
    @ApiResponse(responseCode = "409", description = "externalId deja utilise pour cette source")
    @PostMapping
    public ResponseEntity<OrderResponse> create(@Valid @RequestBody OrderRequest request) {
        String merchantId = currentUser.merchantScope().orElse(request.merchantId());
        return ResponseEntity.status(HttpStatus.CREATED).body(orderService.create(request.withMerchantId(merchantId)));
    }

    // Declare AVANT /{id} par lisibilite ; Spring prefere de toute facon le chemin litteral "/queue"
    @Operation(summary = "Prendre la prochaine commande a appeler (204 si la file est vide)",
            description = "Roles : AGENT, ADMIN. La plus ancienne commande est attribuee a l'agent connecte.")
    @ApiResponse(responseCode = "200", description = "Commande attribuee a l'agent", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "204", description = "File vide", content = @Content)
    @GetMapping("/queue")
    public ResponseEntity<OrderResponse> nextInQueue(@RequestParam(required = false) String agentId) {
        return orderService.takeNextFromQueue(currentUser.actor(agentId))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @Operation(summary = "Lister les commandes (filtres facultatifs : status, merchantId)",
            description = "Roles : AGENT, ADMIN, SUPPORT, MERCHANT, LOGISTICS, FINANCE_AGENT, SERVICE. Un marchand ne voit que ses commandes.")
    @ApiResponse(responseCode = "200", description = "Liste, la plus recente d'abord", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Statut inconnu")
    @GetMapping
    public List<OrderResponse> findAll(@RequestParam(required = false) OrderStatus status,
                                       @RequestParam(required = false) String merchantId) {
        return orderService.findAll(status, currentUser.merchantScope().orElse(merchantId));
    }

    @Operation(summary = "Consulter une commande",
            description = "Roles : AGENT, ADMIN, SUPPORT, MERCHANT, LOGISTICS, FINANCE_AGENT, SERVICE.")
    @ApiResponse(responseCode = "200", description = "Commande trouvee", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Commande introuvable, ou commande d'un autre marchand")
    @GetMapping("/{id}")
    public OrderResponse getById(@PathVariable Long id) {
        return orderService.getById(id, currentUser.merchantScope());
    }

    @Operation(summary = "Modifier le client ou les articles, avant la confirmation",
            description = "Roles : MERCHANT (ses commandes), AGENT, ADMIN. Le total est recalcule.")
    @ApiResponse(responseCode = "200", description = "Commande modifiee", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Champ manquant ou invalide")
    @ApiResponse(responseCode = "404", description = "Commande introuvable, ou commande d'un autre marchand")
    @ApiResponse(responseCode = "409", description = "Commande deja confirmee, annulee ou cloturee")
    @PutMapping("/{id}")
    public OrderResponse update(@PathVariable Long id, @Valid @RequestBody UpdateOrderRequest request) {
        return orderService.update(id, request, currentUser.merchantScope());
    }

    @Operation(summary = "Supprimer une commande saisie par erreur",
            description = "Roles : MERCHANT (ses commandes), AGENT, ADMIN. Seulement une commande manuelle que personne n'a encore traitee.")
    @ApiResponse(responseCode = "204", description = "Commande supprimee")
    @ApiResponse(responseCode = "404", description = "Commande introuvable, ou commande d'un autre marchand")
    @ApiResponse(responseCode = "409", description = "Commande deja en cours de traitement, ou recue d'une boutique")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        orderService.delete(id, currentUser.merchantScope());
    }

    @Operation(summary = "Historique des statuts d'une commande",
            description = "Roles : AGENT, ADMIN, SUPPORT, MERCHANT, LOGISTICS, FINANCE_AGENT, SERVICE.")
    @ApiResponse(responseCode = "200", description = "Changements de statut", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Commande introuvable, ou commande d'un autre marchand")
    @GetMapping("/{id}/history")
    public List<HistoryResponse> getHistory(@PathVariable Long id) {
        return orderService.getHistory(id, currentUser.merchantScope());
    }

    @Operation(summary = "Tracer une tentative d'appel",
            description = "Roles : AGENT, ADMIN. Sans reponse, la commande passe a TO_CALL_BACK.")
    @ApiResponse(responseCode = "201", description = "Appel enregistre", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Champ manquant ou invalide")
    @ApiResponse(responseCode = "404", description = "Commande introuvable, ou commande d'un autre marchand")
    @ApiResponse(responseCode = "409", description = "Commande deja traitee")
    @PostMapping("/{id}/calls")
    public ResponseEntity<OrderResponse> registerCall(@PathVariable Long id,
                                                      @Valid @RequestBody CallRequest request) {
        CallRequest call = new CallRequest(currentUser.actor(request.agentId()), request.outcome());
        return ResponseEntity.status(HttpStatus.CREATED).body(orderService.registerCall(id, call));
    }

    @Operation(summary = "Confirmer une commande et deduire le stock chez M1 (409 stock insuffisant, 503 M1 indisponible)",
            description = "Roles : AGENT, ADMIN. Publie ORDER_CONFIRMED (lu par M4 et M7).")
    @ApiResponse(responseCode = "200", description = "Commande confirmee, stock deduit", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Champ manquant ou invalide")
    @ApiResponse(responseCode = "404", description = "Commande introuvable, ou produit introuvable chez M1")
    @ApiResponse(responseCode = "409", description = "Stock insuffisant, ou commande deja traitee")
    @ApiResponse(responseCode = "503", description = "M1 ou Keycloak indisponible : rien n'est confirme")
    @PutMapping("/{id}/confirm")
    public OrderResponse confirm(@PathVariable Long id, @Valid @RequestBody ConfirmRequest request) {
        return orderService.confirm(id, new ConfirmRequest(
                currentUser.actor(request.agentId()), request.verifiedAddress(), request.notes()));
    }

    @Operation(summary = "Annuler une commande (apres 3 appels sans reponse ou refus du client)",
            description = "Roles : AGENT, ADMIN. Publie ORDER_CANCELLED (lu par M1 et M7).")
    @ApiResponse(responseCode = "200", description = "Commande annulee", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Commande introuvable, ou commande d'un autre marchand")
    @ApiResponse(responseCode = "409", description = "Trop tot (moins de 3 appels sans reponse), ou commande deja traitee")
    @PutMapping("/{id}/cancel")
    public OrderResponse cancel(@PathVariable Long id, @Valid @RequestBody CancelRequest request) {
        return orderService.cancel(id, new CancelRequest(currentUser.actor(request.agentId()), request.reason()));
    }

    @Operation(summary = "Cloturer une commande livree (CONFIRMED -> CLOSED)",
            description = "Roles : LOGISTICS, ADMIN. M4 le fait aussi tout seul quand le colis est livre.")
    @ApiResponse(responseCode = "200", description = "Commande cloturee", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "Commande introuvable, ou commande d'un autre marchand")
    @ApiResponse(responseCode = "409", description = "La commande n'est pas CONFIRMED")
    @PutMapping("/{id}/close")
    public OrderResponse close(@PathVariable Long id, @Valid @RequestBody CloseRequest request) {
        return orderService.close(id, new CloseRequest(currentUser.actor(request.agentId())));
    }
}
