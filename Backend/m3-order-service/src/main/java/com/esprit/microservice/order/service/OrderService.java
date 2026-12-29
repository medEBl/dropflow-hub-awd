package com.esprit.microservice.order.service;

import com.esprit.microservice.order.client.DeductRequest;
import com.esprit.microservice.order.client.DeductResponse;
import com.esprit.microservice.order.exception.BadRequestException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import com.esprit.microservice.order.client.ProductClient;
import com.esprit.microservice.order.dto.CallRequest;
import com.esprit.microservice.order.dto.CancelRequest;
import com.esprit.microservice.order.dto.CloseRequest;
import com.esprit.microservice.order.dto.ConfirmRequest;
import com.esprit.microservice.order.dto.CustomerRequest;
import com.esprit.microservice.order.dto.OrderItemRequest;
import com.esprit.microservice.order.event.ExternalOrderImportedEvent;
import com.esprit.microservice.order.dto.HistoryResponse;
import com.esprit.microservice.order.dto.OrderMapper;
import com.esprit.microservice.order.dto.OrderRequest;
import com.esprit.microservice.order.dto.OrderResponse;
import com.esprit.microservice.order.dto.UpdateOrderRequest;
import com.esprit.microservice.order.entity.ConfirmationAttempt;
import com.esprit.microservice.order.entity.Customer;
import com.esprit.microservice.order.entity.Order;
import com.esprit.microservice.order.entity.OrderStatusHistory;
import com.esprit.microservice.order.enums.CallOutcome;
import com.esprit.microservice.order.enums.OrderStatus;
import com.esprit.microservice.order.exception.ConflictException;
import com.esprit.microservice.order.exception.ResourceNotFoundException;
import com.esprit.microservice.order.exception.ServiceUnavailableException;
import com.esprit.microservice.order.repository.ConfirmationAttemptRepository;
import com.esprit.microservice.order.repository.CustomerRepository;
import com.esprit.microservice.order.producer.OrderEventProducer;
import com.esprit.microservice.order.repository.OrderRepository;
import feign.FeignException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final ObjectMapper JSON = new ObjectMapper();   // lit le code d'erreur renvoye par M1

    // Nombre d'appels sans reponse avant de pouvoir annuler (regle de la spec)
    public static final int MAX_NO_ANSWER_ATTEMPTS = 3;

    private static final String MANUAL = "MANUAL";         // source d'une commande saisie a la main
    private static final String LOGISTICS_SERVICE = "M4";   // auteur ecrit dans l'historique pour les messages de M4
    private static final int NOTES_MAX_LENGTH = 255;          // taille de la colonne orders.notes

    // Statuts dans lesquels une commande est encore "a appeler"
    private static final Set<OrderStatus> CALLABLE = Set.of(OrderStatus.PENDING_CALL, OrderStatus.TO_CALL_BACK);

    private final OrderRepository orderRepository;
    private final CustomerRepository customerRepository;
    private final ConfirmationAttemptRepository attemptRepository;
    private final ProductClient productClient;   // client Feign vers M1
    private final OrderEventProducer eventProducer;   // publication RabbitMQ
    private final CircuitBreaker m1Breaker;           // coupe les appels a M1 quand il est en panne

    public OrderService(OrderRepository orderRepository,
                        CustomerRepository customerRepository,
                        ConfirmationAttemptRepository attemptRepository,
                        ProductClient productClient,
                        OrderEventProducer eventProducer,
                        CircuitBreakerRegistry circuitBreakers) {
        this.orderRepository = orderRepository;
        this.customerRepository = customerRepository;
        this.attemptRepository = attemptRepository;
        this.productClient = productClient;
        this.eventProducer = eventProducer;
        this.m1Breaker = circuitBreakers.circuitBreaker("produits-service");
    }

    // POST /api/orders : saisie manuelle d'une commande
    @Transactional
    public OrderResponse create(OrderRequest request) {
        Order order = OrderMapper.toEntity(request);
        if (order.getSource() == null || order.getSource().isBlank()) {
            order.setSource(MANUAL);
        }
        if (order.getExternalId() == null || order.getExternalId().isBlank()) {
            order.setExternalId("MAN-" + UUID.randomUUID());
        }
        // Meme commande Shopify recue deux fois : on refuse le doublon
        if (orderRepository.existsBySourceAndExternalId(order.getSource(), order.getExternalId())) {
            throw new ConflictException("La commande " + order.getExternalId()
                    + " existe deja pour la source " + order.getSource());
        }

        Customer customer = customerRepository.save(OrderMapper.toEntity(request.customer()));
        order.setCustomer(customer);
        order.setStatus(OrderStatus.PENDING_CALL);
        order.addHistory(new OrderStatusHistory(null, OrderStatus.PENDING_CALL, "SYSTEM"));

        return OrderMapper.toResponse(orderRepository.save(order));
    }

    // PUT /api/orders/{id} : corriger le client ou les articles, seulement AVANT la confirmation
    // (apres, le stock est deduit chez M1 et le colis se prepare chez M4 -> 409).
    // Ligne verrouillee : une confirmation au meme moment attend la fin de la modification, et inversement.
    @Transactional
    public OrderResponse update(Long id, UpdateOrderRequest request, Optional<String> merchantScope) {
        Order order = findOrderForUpdate(id);
        requireVisible(order, merchantScope);
        requireCallable(order);

        Customer customer = order.getCustomer();
        customer.setFullName(request.customer().fullName());
        customer.setPhone(request.customer().phone());
        customer.setAddress(request.customer().address());
        customer.setCity(request.customer().city());

        order.getItems().clear();                       // orphanRemoval : les anciennes lignes sont supprimees
        request.items().forEach(item -> order.addItem(OrderMapper.toEntity(item)));
        order.setTotalAmount(OrderMapper.totalOf(request.items()));   // toujours recalcule, jamais recu
        return OrderMapper.toResponse(orderRepository.saveAndFlush(order));   // flush : les nouvelles lignes ont leur id
    }

    // DELETE /api/orders/{id} : effacer une commande saisie par erreur.
    // Des qu'un agent s'en occupe, ou si elle vient d'une boutique, on garde sa trace : il faut l'annuler (409).
    @Transactional
    public void delete(Long id, Optional<String> merchantScope) {
        Order order = findOrderForUpdate(id);
        requireVisible(order, merchantScope);
        if (!MANUAL.equals(order.getSource())) {
            throw new ConflictException("Suppression impossible : la commande " + id + " vient d'une boutique");
        }
        if (order.getStatus() != OrderStatus.PENDING_CALL || order.getAssignedAgentId() != null
                || !order.getAttempts().isEmpty()) {
            throw new ConflictException("Suppression impossible : la commande " + id + " est deja en cours de traitement");
        }
        orderRepository.delete(order);                    // cascade : articles et historique
        customerRepository.delete(order.getCustomer());   // chaque commande a sa propre fiche client
    }

    // Appele par le consommateur RabbitMQ : cree la commande a partir d'un import de M2 (deja valide).
    // Une ligne de M2 = un article de M3, avec son SKU (necessaire pour deduire le stock chez M1).
    // L'adresse peut manquer : l'agent la verifie pendant l'appel.
    @Transactional
    public OrderResponse createFromImport(ExternalOrderImportedEvent event) {
        List<OrderItemRequest> items = event.lines().stream()
                .map(line -> new OrderItemRequest(line.productId(), line.sku(), line.quantity(), null, line.unitPrice()))
                .toList();
        OrderRequest request = new OrderRequest(
                event.externalOrderId(),
                event.platform(),                        // source = plateforme (SHOPIFY...)
                event.merchant(),                        // merchantId, sinon shopId
                new CustomerRequest(event.customerName(), event.customerPhone(),
                        event.shippingAddress(), event.shippingCity()),
                items,
                event.totalAmount());                    // null = somme des lignes
        return create(request);
    }

    // GET /api/orders/{id}  (utilise aussi par M6 pour verifier une commande)
    @Transactional(readOnly = true)
    public OrderResponse getById(Long id, Optional<String> merchantScope) {
        return OrderMapper.toResponse(findVisibleOrder(id, merchantScope));
    }

    // GET /api/orders?status=&merchantId=
    @Transactional(readOnly = true)
    public List<OrderResponse> findAll(OrderStatus status, String merchantId) {
        return orderRepository.search(status, merchantId).stream()
                .map(OrderMapper::toResponse)
                .toList();
    }

    // GET /api/orders/{id}/history
    @Transactional(readOnly = true)
    public List<HistoryResponse> getHistory(Long id, Optional<String> merchantScope) {
        return findVisibleOrder(id, merchantScope).getHistory().stream()
                .map(OrderMapper::toResponse)
                .toList();
    }

    // GET /api/orders/queue?agentId= : prochaine commande a appeler.
    // @Transactional est indispensable : le verrou FOR UPDATE ne vit que pendant la transaction.
    @Transactional
    public Optional<OrderResponse> takeNextFromQueue(String agentId) {
        return orderRepository
                .findFirstByStatusInAndAssignedAgentIdIsNullOrderByCreatedAtAsc(CALLABLE)
                .map(order -> {
                    order.setAssignedAgentId(agentId);
                    return OrderMapper.toResponse(order);
                });
    }

    // POST /api/orders/{id}/calls : tracer une tentative d'appel
    @Transactional
    public OrderResponse registerCall(Long id, CallRequest request) {
        Order order = findOrderForUpdate(id);
        requireCallable(order);

        order.addAttempt(new ConfirmationAttempt(request.agentId(), request.outcome()));

        if (request.outcome() != CallOutcome.ANSWERED) {
            // Client injoignable : a rappeler, et la commande retourne dans la file
            order.setAssignedAgentId(null);
            changeStatus(order, OrderStatus.TO_CALL_BACK, request.agentId());
        }
        return OrderMapper.toResponse(orderRepository.save(order));
    }

    // PUT /api/orders/{id}/confirm : confirmer la commande apres l'appel client.
    // Etape 1 : M1 deduit le stock de chaque produit (appel synchrone Feign), une seule fois par SKU.
    // Etape 2 : seulement si M1 a accepte, on passe la commande a CONFIRMED.
    @Transactional
    public OrderResponse confirm(Long id, ConfirmRequest request) {
        Order order = findOrderForUpdate(id);
        requireCallable(order);

        quantitiesBySku(order).forEach((product, quantity) -> deductStock(order, product, quantity));

        order.getCustomer().setAddress(request.verifiedAddress());   // adresse verifiee pendant l'appel
        order.setNotes(request.notes());
        order.setAssignedAgentId(request.agentId());
        changeStatus(order, OrderStatus.CONFIRMED, request.agentId());
        Order saved = orderRepository.save(order);
        eventProducer.publishOrderConfirmed(saved);   // ORDER_CONFIRMED vers M4 et M7
        return OrderMapper.toResponse(saved);
    }

    private record ProductSku(String productId, String sku) {
    }

    // Additionne les quantites des lignes qui ont le meme produit et le meme SKU.
    // M1 ne deduit qu'une fois par commande et par SKU (idempotence) : un 2e appel pour une 2e ligne serait pris
    // pour une repetition (stock faux), ou refuse si la quantite est differente.
    private static Map<ProductSku, Integer> quantitiesBySku(Order order) {
        Map<ProductSku, Integer> quantities = new LinkedHashMap<>();   // garde l'ordre des lignes
        order.getItems().forEach(item -> quantities.merge(
                new ProductSku(item.getProductId(), item.getVariantSku()), item.getQuantity(), Integer::sum));
        return quantities;
    }

    // Appelle M1 (avec le jeton SERVICE de M3, voir M1ClientConfig) et traduit ses erreurs en exceptions metier de M3
    private void deductStock(Order order, ProductSku product, int quantity) {
        String productId = product.productId();
        String sku = product.sku();
        if (sku == null || sku.isBlank()) {
            throw new BadRequestException("L'article " + productId + " n'a pas de variantSku : M1 ne peut pas deduire le stock");
        }
        try {
            DeductResponse response = m1Breaker.executeSupplier(() -> productClient.deduct(productId,
                    new DeductRequest(String.valueOf(order.getId()), sku, quantity, order.getMerchantId())));
            log.info("M1 : stock deduit pour la commande {} ({} / {} x{}, source {}, deja deduit = {})",
                    order.getId(), productId, sku, quantity, response.source(), response.duplicate());
        } catch (FeignException.Conflict e) {                 // 409 de M1 (INSUFFICIENT_STOCK...)
            String code = m1Code(e);
            throw new ConflictException("INSUFFICIENT_STOCK".equals(code)
                    ? "Stock insuffisant chez M1 pour " + productId + " / " + sku
                    : "M1 refuse la deduction pour " + productId + " / " + sku + " (" + code + ")");
        } catch (FeignException.NotFound e) {                 // 404 de M1 : produit ou SKU inconnu
            throw new ResourceNotFoundException("Produit ou SKU introuvable chez M1 : " + productId + " / " + sku);
        } catch (FeignException.BadRequest e) {               // 400 de M1 : demande refusee
            throw new BadRequestException("M1 refuse la demande de deduction pour " + productId + " / " + sku
                    + " (" + m1Code(e) + ")");
        } catch (FeignException.Unauthorized | FeignException.Forbidden e) {   // 401 / 403 : probleme de configuration
            log.error("M1 refuse le jeton de M3 ({}) : verifier le client Keycloak m3-order-service (role SERVICE)", e.status());
            throw new ServiceUnavailableException("M3 n'est pas autorise a deduire le stock chez M1 : la commande n'est pas confirmee");
        } catch (FeignException | CallNotPermittedException e) {   // M1 arrete, timeout, erreur 5xx... ou circuit OPEN
            throw new ServiceUnavailableException(
                    "M1 (Produits & Stock) est indisponible : la commande n'est pas confirmee");
        } catch (OAuth2AuthorizationException | IllegalStateException e) {   // Keycloak n'a pas donne de jeton SERVICE
            log.error("Jeton SERVICE indisponible pour appeler M1 : {}", e.getMessage());
            throw new ServiceUnavailableException(
                    "Keycloak est indisponible (jeton SERVICE de M3) : la commande n'est pas confirmee");
        }
    }

    // Les erreurs de M1 sont au format RFC 7807 avec un champ "code" (ex : INSUFFICIENT_STOCK)
    private static String m1Code(FeignException e) {
        try {
            JsonNode body = JSON.readTree(e.contentUTF8());
            return body.path("code").asText("HTTP_" + e.status());
        } catch (Exception parseError) {
            return "HTTP_" + e.status();
        }
    }

    // PUT /api/orders/{id}/cancel
    @Transactional
    public OrderResponse cancel(Long id, CancelRequest request) {
        Order order = findOrderForUpdate(id);
        requireCallable(order);

        long noAnswer = attemptRepository.countByOrderIdAndOutcome(id, CallOutcome.NO_ANSWER);
        long answered = attemptRepository.countByOrderIdAndOutcome(id, CallOutcome.ANSWERED);
        // Annulation possible si le client est injoignable apres 3 appels, ou s'il a ete joint (refus)
        if (noAnswer < MAX_NO_ANSWER_ATTEMPTS && answered == 0) {
            throw new ConflictException("Annulation impossible : il faut au moins "
                    + MAX_NO_ANSWER_ATTEMPTS + " appels sans reponse (actuellement " + noAnswer + ")");
        }

        order.setNotes(request.reason());
        order.setAssignedAgentId(null);
        changeStatus(order, OrderStatus.CANCELLED, request.agentId());
        Order saved = orderRepository.save(order);
        eventProducer.publishOrderCancelled(saved);   // ORDER_CANCELLED (journalisation M7)
        return OrderMapper.toResponse(saved);
    }

    // PUT /api/orders/{id}/close : commande livree -> CLOSED (lue par M6 avant un echange)
    @Transactional
    public OrderResponse close(Long id, CloseRequest request) {
        Order order = findOrderForUpdate(id);
        requireConfirmed(order, "Cloture");   // on ne cloture qu'une commande confirmee
        changeStatus(order, OrderStatus.CLOSED, request.agentId());
        return OrderMapper.toResponse(orderRepository.save(order));
    }

    // ---------- resultat de la livraison (messages de M4) ----------
    // Ces deux methodes renvoient true si la commande a change, false s'il n'y a rien a faire (doublon...).
    // Elles prennent le meme verrou que l'API : un clic sur "Cloturer" au meme moment ne pose pas de probleme.

    // shipment.delivered : le colis est livre -> CLOSED
    @Transactional
    public boolean closeDelivered(Long id) {
        Order order = findOrderForUpdate(id);
        if (order.getStatus() == OrderStatus.CLOSED) {      // message recu deux fois, ou deja cloturee a la main
            return false;
        }
        requireConfirmed(order, "Cloture");
        changeStatus(order, OrderStatus.CLOSED, LOGISTICS_SERVICE);
        orderRepository.save(order);
        return true;
    }

    // shipment.failed : la livraison a echoue -> CANCELLED, et ORDER_CANCELLED demande a M1 de rendre le stock
    @Transactional
    public boolean cancelAfterFailedDelivery(Long id, String reason) {
        Order order = findOrderForUpdate(id);
        // CANCELLED : message recu deux fois, M1 a deja rendu le stock.
        // CLOSED : la commande est deja livree, donc c'est le colis de remplacement d'un echange (M6) qui a echoue.
        if (order.getStatus() == OrderStatus.CANCELLED || order.getStatus() == OrderStatus.CLOSED) {
            return false;
        }
        requireConfirmed(order, "Annulation apres livraison");
        String notes = "Echec de livraison : " + (reason == null || reason.isBlank() ? "raison inconnue" : reason.trim());
        order.setNotes(notes.substring(0, Math.min(notes.length(), NOTES_MAX_LENGTH)));
        changeStatus(order, OrderStatus.CANCELLED, LOGISTICS_SERVICE);
        eventProducer.publishOrderCancelled(orderRepository.save(order));   // M1 (remise en stock) et M7
        return true;
    }

    // ---------- methodes privees ----------

    // La commande d'un autre marchand repond 404, comme si elle n'existait pas (merchantScope vide = personnel)
    private Order findVisibleOrder(Long id, Optional<String> merchantScope) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Commande introuvable : " + id));
        requireVisible(order, merchantScope);
        return order;
    }

    private void requireVisible(Order order, Optional<String> merchantScope) {
        if (merchantScope.isPresent() && !merchantScope.get().equals(order.getMerchantId())) {
            throw new ResourceNotFoundException("Commande introuvable : " + order.getId());
        }
    }

    // Meme recherche, mais la ligne est verrouillee jusqu'au commit (voir OrderRepository.findByIdForUpdate)
    private Order findOrderForUpdate(Long id) {
        return orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Commande introuvable : " + id));
    }

    private void requireCallable(Order order) {
        if (!CALLABLE.contains(order.getStatus())) {
            throw new ConflictException("La commande " + order.getId()
                    + " est deja au statut " + order.getStatus());
        }
    }

    private void requireConfirmed(Order order, String action) {
        if (order.getStatus() != OrderStatus.CONFIRMED) {
            throw new ConflictException(action + " impossible : la commande " + order.getId()
                    + " est au statut " + order.getStatus());
        }
    }

    // Change le statut ET ecrit une ligne d'historique
    private void changeStatus(Order order, OrderStatus newStatus, String changedBy) {
        OrderStatus old = order.getStatus();
        if (old == newStatus) {
            return;
        }
        order.setStatus(newStatus);
        order.addHistory(new OrderStatusHistory(old, newStatus, changedBy));
    }
}
