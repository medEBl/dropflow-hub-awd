package com.esprit.microservice.order.service;

import com.esprit.microservice.order.dto.UpdateOrderRequest;
import com.esprit.microservice.order.client.DeductRequest;
import com.esprit.microservice.order.client.DeductResponse;
import com.esprit.microservice.order.client.ProductClient;
import com.esprit.microservice.order.dto.CallRequest;
import com.esprit.microservice.order.dto.CancelRequest;
import com.esprit.microservice.order.dto.CloseRequest;
import com.esprit.microservice.order.dto.ConfirmRequest;
import com.esprit.microservice.order.dto.CustomerRequest;
import com.esprit.microservice.order.dto.OrderItemRequest;
import com.esprit.microservice.order.dto.OrderRequest;
import com.esprit.microservice.order.dto.OrderResponse;
import com.esprit.microservice.order.entity.Customer;
import com.esprit.microservice.order.entity.Order;
import com.esprit.microservice.order.entity.OrderItem;
import com.esprit.microservice.order.enums.CallOutcome;
import com.esprit.microservice.order.enums.OrderStatus;
import com.esprit.microservice.order.exception.ConflictException;
import com.esprit.microservice.order.exception.ResourceNotFoundException;
import com.esprit.microservice.order.exception.ServiceUnavailableException;
import com.esprit.microservice.order.producer.OrderEventProducer;
import com.esprit.microservice.order.repository.ConfirmationAttemptRepository;
import com.esprit.microservice.order.repository.CustomerRepository;
import com.esprit.microservice.order.repository.OrderRepository;
import feign.FeignException;
import feign.Request;
import feign.Response;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// Regles metier de M3, sans MySQL, sans RabbitMQ et sans M1 : Mockito les remplace par des faux (mocks).
// On teste donc seulement les decisions de OrderService.
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)   // la preparation commune ne sert pas a tous les tests
class OrderServiceTest {

    private static final long ID = 42L;
    private static final ConfirmRequest CONFIRM = new ConfirmRequest("agent1", "12 rue de Tunis", "apres 17h");

    @Mock private OrderRepository orderRepository;
    @Mock private CustomerRepository customerRepository;
    @Mock private ConfirmationAttemptRepository attemptRepository;
    @Mock private ProductClient productClient;
    @Mock private OrderEventProducer eventProducer;

    // Memes regles que application.properties : 5 appels au minimum, les reponses 4xx ne comptent pas
    private final CircuitBreakerRegistry circuitBreakers = CircuitBreakerRegistry.of(CircuitBreakerConfig.custom()
            .slidingWindowSize(10).minimumNumberOfCalls(5)
            .ignoreExceptions(FeignException.FeignClientException.class).build());

    private OrderService service;
    private Order order;

    @BeforeEach
    void setUp() {
        service = new OrderService(orderRepository, customerRepository, attemptRepository, productClient, eventProducer,
                circuitBreakers);
        order = new Order();
        order.setId(ID);
        order.setMerchantId("mrc_007");
        order.setSource("MANUAL");
        order.setCustomer(new Customer());
        order.addItem(new OrderItem("prd_1", "HOOD-BLK-M", 2, new BigDecimal("34.50"), new BigDecimal("59.00")));

        when(orderRepository.findById(ID)).thenReturn(Optional.of(order));
        when(orderRepository.findByIdForUpdate(ID)).thenReturn(Optional.of(order));
        when(orderRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        when(orderRepository.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        when(customerRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        // Compte les vrais appels ajoutes a la commande, comme le ferait la requete SQL
        when(attemptRepository.countByOrderIdAndOutcome(anyLong(), any())).thenAnswer(call ->
                order.getAttempts().stream().filter(a -> a.getOutcome() == call.getArgument(1)).count());
        when(productClient.deduct(anyString(), any())).thenReturn(
                new DeductResponse("prd_1", "HOOD-BLK-M", "42", 2, "SHARED", false, 10));
    }

    private void call(CallOutcome outcome) {
        service.registerCall(ID, new CallRequest("agent1", outcome));
    }

    // Reponse d'erreur de M1 (format RFC 7807 avec un champ "code")
    private static FeignException m1Error(int status, String code) {
        Request request = Request.create(Request.HttpMethod.PUT, "/api/products/prd_1/deduct", Map.of(), null,
                StandardCharsets.UTF_8, null);
        return FeignException.errorStatus("deduct", Response.builder().status(status).request(request)
                .headers(Map.of()).body("{\"code\":\"" + code + "\"}", StandardCharsets.UTF_8).build());
    }

    // ---------- appels et annulation ----------

    @Test
    @DisplayName("Client injoignable : a rappeler, et la commande retourne dans la file")
    void noAnswerPutsTheOrderBackInTheQueue() {
        order.setAssignedAgentId("agent1");

        call(CallOutcome.NO_ANSWER);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.TO_CALL_BACK);
        assertThat(order.getAssignedAgentId()).isNull();
        assertThat(order.getAttempts()).hasSize(1);
    }

    @Test
    @DisplayName("Annulation refusee apres 2 appels sans reponse, acceptee apres le 3e")
    void cancelNeedsThreeUnansweredCalls() {
        CancelRequest cancel = new CancelRequest("agent1", "injoignable");
        call(CallOutcome.NO_ANSWER);
        call(CallOutcome.NO_ANSWER);

        assertThatThrownBy(() -> service.cancel(ID, cancel))
                .isInstanceOf(ConflictException.class).hasMessageContaining("actuellement 2");
        assertThat(order.getStatus()).isEqualTo(OrderStatus.TO_CALL_BACK);
        verify(eventProducer, never()).publishOrderCancelled(any());

        call(CallOutcome.NO_ANSWER);
        service.cancel(ID, cancel);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        verify(eventProducer).publishOrderCancelled(order);
    }

    @Test
    @DisplayName("Client joint qui refuse : annulation possible tout de suite")
    void cancelIsAllowedWhenTheCustomerAnswered() {
        call(CallOutcome.ANSWERED);

        assertThat(service.cancel(ID, new CancelRequest("agent1", "refus")).status()).isEqualTo(OrderStatus.CANCELLED);
    }

    // ---------- modification avant la confirmation ----------

    private static final UpdateOrderRequest UPDATE = new UpdateOrderRequest(
            new CustomerRequest("Amira", "+21620111222", "7 avenue de Carthage", "Tunis"),
            List.of(new OrderItemRequest("prd_1", "HOOD-BLK-M", 3, new BigDecimal("34.50"), new BigDecimal("59.00")),
                    new OrderItemRequest("prd_2", "MUG-BLK", 1, new BigDecimal("8.00"), new BigDecimal("20.00"))));

    @Test
    @DisplayName("Modification : client et articles remplaces, total recalcule, statut inchange, M1 pas appele")
    void updateReplacesCustomerAndItems() {
        order.setStatus(OrderStatus.TO_CALL_BACK);

        service.update(ID, UPDATE, Optional.of("mrc_007"));

        assertThat(order.getCustomer().getAddress()).isEqualTo("7 avenue de Carthage");
        assertThat(order.getItems()).extracting(OrderItem::getVariantSku).containsExactly("HOOD-BLK-M", "MUG-BLK");
        assertThat(order.getTotalAmount()).isEqualByComparingTo("197.00");
        assertThat(order.getStatus()).isEqualTo(OrderStatus.TO_CALL_BACK);
        verifyNoInteractions(productClient, eventProducer);
    }

    @Test
    @DisplayName("Modification refusee (409) apres la confirmation, l'annulation ou la cloture")
    void updateIsRefusedOnceTheOrderIsHandled() {
        for (OrderStatus done : List.of(OrderStatus.CONFIRMED, OrderStatus.CANCELLED, OrderStatus.CLOSED)) {
            order.setStatus(done);
            assertThatThrownBy(() -> service.update(ID, UPDATE, Optional.empty())).isInstanceOf(ConflictException.class);
        }
        assertThat(order.getItems()).hasSize(1);
    }

    @Test
    @DisplayName("Un marchand ne peut pas modifier la commande d'un autre : 404")
    void updateOfAnotherMerchantIsNotFound() {
        assertThatThrownBy(() -> service.update(ID, UPDATE, Optional.of("mrc_008")))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThat(order.getItems()).hasSize(1);
    }

    // ---------- confirmation et stock (M1) ----------

    @Test
    @DisplayName("Confirmation : M1 deduit le stock, puis la commande est confirmee et annoncee")
    void confirmDeductsTheStockThenPublishes() {
        OrderResponse response = service.confirm(ID, CONFIRM);

        verify(productClient).deduct("prd_1", new DeductRequest("42", "HOOD-BLK-M", 2, "mrc_007"));
        verify(eventProducer).publishOrderConfirmed(order);
        assertThat(response.status()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(order.getCustomer().getAddress()).isEqualTo("12 rue de Tunis");
        assertThat(order.getHistory()).singleElement().satisfies(h -> {
            assertThat(h.getFromStatus()).isEqualTo(OrderStatus.PENDING_CALL);
            assertThat(h.getToStatus()).isEqualTo(OrderStatus.CONFIRMED);
            assertThat(h.getChangedBy()).isEqualTo("agent1");
        });
    }

    @Test
    @DisplayName("Meme SKU sur deux lignes : un seul appel a M1, avec la quantite totale")
    void sameSkuOnTwoLinesIsDeductedOnce() {
        order.addItem(new OrderItem("prd_2", "MUG-BLK", 1, new BigDecimal("10.00"), new BigDecimal("29.00")));
        order.addItem(new OrderItem("prd_1", "HOOD-BLK-M", 1, new BigDecimal("34.50"), new BigDecimal("59.00")));

        service.confirm(ID, CONFIRM);

        verify(productClient).deduct("prd_1", new DeductRequest("42", "HOOD-BLK-M", 3, "mrc_007"));   // 2 + 1
        verify(productClient).deduct("prd_2", new DeductRequest("42", "MUG-BLK", 1, "mrc_007"));
        verifyNoMoreInteractions(productClient);
        assertThat(order.getItems()).hasSize(3);   // les lignes de la commande ne changent pas
    }

    @Test
    @DisplayName("Stock insuffisant chez M1 : 409 et la commande ne change pas")
    void insufficientStockLeavesTheOrderUnchanged() {
        when(productClient.deduct(anyString(), any())).thenThrow(m1Error(409, "INSUFFICIENT_STOCK"));

        assertThatThrownBy(() -> service.confirm(ID, CONFIRM))
                .isInstanceOf(ConflictException.class).hasMessageContaining("Stock insuffisant");
        assertOrderNotConfirmed();
    }

    @Test
    @DisplayName("M1 en panne : 503 et la commande ne change pas")
    void m1DownLeavesTheOrderUnchanged() {
        when(productClient.deduct(anyString(), any())).thenThrow(m1Error(500, "BOOM"));

        assertThatThrownBy(() -> service.confirm(ID, CONFIRM)).isInstanceOf(ServiceUnavailableException.class);
        assertOrderNotConfirmed();
    }

    @Test
    @DisplayName("Produit inconnu chez M1 : 404 et la commande ne change pas")
    void unknownProductLeavesTheOrderUnchanged() {
        when(productClient.deduct(anyString(), any())).thenThrow(m1Error(404, "PRODUCT_NOT_FOUND"));

        assertThatThrownBy(() -> service.confirm(ID, CONFIRM)).isInstanceOf(ResourceNotFoundException.class);
        assertOrderNotConfirmed();
    }

    @Test
    @DisplayName("Circuit breaker : apres 5 pannes, M3 repond 503 sans appeler M1")
    void theCircuitOpensAfterFiveFailures() {
        when(productClient.deduct(anyString(), any())).thenThrow(m1Error(500, "BOOM"));

        for (int i = 0; i < 7; i++) {
            assertThatThrownBy(() -> service.confirm(ID, CONFIRM)).isInstanceOf(ServiceUnavailableException.class);
        }

        verify(productClient, times(5)).deduct(anyString(), any());
        assertThat(circuitBreakers.circuitBreaker("produits-service").getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertOrderNotConfirmed();
    }

    @Test
    @DisplayName("Circuit breaker : un stock insuffisant n'est pas une panne, le circuit reste ferme")
    void businessAnswersDoNotOpenTheCircuit() {
        when(productClient.deduct(anyString(), any())).thenThrow(m1Error(409, "INSUFFICIENT_STOCK"));

        for (int i = 0; i < 7; i++) {
            assertThatThrownBy(() -> service.confirm(ID, CONFIRM)).isInstanceOf(ConflictException.class);
        }

        verify(productClient, times(7)).deduct(anyString(), any());
        assertThat(circuitBreakers.circuitBreaker("produits-service").getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    // ---------- suppression d'une saisie par erreur ----------

    @Test
    @DisplayName("Suppression : une commande manuelle que personne n'a traitee, avec sa fiche client")
    void aMistakeCanBeDeleted() {
        service.delete(ID, Optional.of("mrc_007"));

        verify(orderRepository).delete(order);
        verify(customerRepository).delete(order.getCustomer());
        verifyNoInteractions(productClient, eventProducer);
    }

    @Test
    @DisplayName("Suppression refusee : autre marchand (404), agent dessus, deja appelee, deja traitee ou venue d'une boutique (409)")
    void aHandledOrderIsNeverDeleted() {
        assertThatThrownBy(() -> service.delete(ID, Optional.of("mrc_008"))).isInstanceOf(ResourceNotFoundException.class);

        order.setAssignedAgentId("agent1");
        assertDeleteRefused();
        order.setAssignedAgentId(null);

        for (OrderStatus status : List.of(OrderStatus.TO_CALL_BACK, OrderStatus.CONFIRMED, OrderStatus.CANCELLED, OrderStatus.CLOSED)) {
            order.setStatus(status);
            assertDeleteRefused();
        }
        order.setStatus(OrderStatus.PENDING_CALL);

        order.setSource("SHOPIFY");
        assertDeleteRefused();
        order.setSource("MANUAL");

        call(CallOutcome.ANSWERED);
        assertDeleteRefused();
        verify(orderRepository, never()).delete(any());
    }

    private void assertDeleteRefused() {
        assertThatThrownBy(() -> service.delete(ID, Optional.empty())).isInstanceOf(ConflictException.class);
    }

    private void assertOrderNotConfirmed() {
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_CALL);
        assertThat(order.getHistory()).isEmpty();
        verify(orderRepository, never()).save(any());
        verifyNoInteractions(eventProducer);
    }

    @ParameterizedTest(name = "statut {0}")
    @EnumSource(value = OrderStatus.class, names = {"CONFIRMED", "CANCELLED", "CLOSED"})
    @DisplayName("Commande deja traitee : ni appel, ni confirmation, ni annulation, et M1 n'est pas appele")
    void finishedOrderCannotBeProcessedAgain(OrderStatus finished) {
        order.setStatus(finished);

        assertThatThrownBy(() -> call(CallOutcome.ANSWERED)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.confirm(ID, CONFIRM)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.cancel(ID, new CancelRequest("agent1", "x"))).isInstanceOf(ConflictException.class);
        assertThat(order.getStatus()).isEqualTo(finished);
        verifyNoInteractions(productClient, eventProducer);
    }

    // ---------- cloture (lue par M6) ----------

    @ParameterizedTest(name = "depuis {0}")
    @EnumSource(OrderStatus.class)
    @DisplayName("Cloture : seulement depuis CONFIRMED")
    void onlyAConfirmedOrderCanBeClosed(OrderStatus from) {
        order.setStatus(from);
        CloseRequest close = new CloseRequest("logistic1");

        if (from == OrderStatus.CONFIRMED) {
            assertThat(service.close(ID, close).status()).isEqualTo(OrderStatus.CLOSED);
        } else {
            assertThatThrownBy(() -> service.close(ID, close)).isInstanceOf(ConflictException.class);
            assertThat(order.getStatus()).isEqualTo(from);
        }
    }

    // ---------- resultat de la livraison (messages de M4) ----------

    @ParameterizedTest(name = "depuis {0}")
    @EnumSource(OrderStatus.class)
    @DisplayName("Colis livre : CONFIRMED devient CLOSED, une commande deja cloturee est ignoree, le reste est refuse")
    void deliveredParcelClosesOnlyAConfirmedOrder(OrderStatus from) {
        order.setStatus(from);

        switch (from) {
            case CONFIRMED -> {
                assertThat(service.closeDelivered(ID)).isTrue();
                assertThat(order.getStatus()).isEqualTo(OrderStatus.CLOSED);
                assertThat(order.getHistory()).singleElement().satisfies(h -> assertThat(h.getChangedBy()).isEqualTo("M4"));
            }
            case CLOSED -> assertThat(service.closeDelivered(ID)).isFalse();
            default -> assertThatThrownBy(() -> service.closeDelivered(ID)).isInstanceOf(ConflictException.class);
        }
        if (from != OrderStatus.CONFIRMED) {
            assertThat(order.getStatus()).isEqualTo(from);
            assertThat(order.getHistory()).isEmpty();
        }
        verifyNoInteractions(eventProducer);
    }

    @ParameterizedTest(name = "depuis {0}")
    @EnumSource(OrderStatus.class)
    @DisplayName("Livraison echouee : seule une commande CONFIRMED est annulee, et M1 rend le stock une seule fois")
    void failedDeliveryCancelsOnlyAConfirmedOrder(OrderStatus from) {
        order.setStatus(from);

        switch (from) {
            case CONFIRMED -> {
                assertThat(service.cancelAfterFailedDelivery(ID, "Client absent")).isTrue();
                assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
                assertThat(order.getNotes()).isEqualTo("Echec de livraison : Client absent");
                assertThat(order.getHistory()).singleElement().satisfies(h -> assertThat(h.getChangedBy()).isEqualTo("M4"));
                verify(eventProducer).publishOrderCancelled(order);
            }
            // CANCELLED = doublon ; CLOSED = colis de remplacement d'un echange (M6)
            case CANCELLED, CLOSED -> assertThat(service.cancelAfterFailedDelivery(ID, "Client absent")).isFalse();
            default -> assertThatThrownBy(() -> service.cancelAfterFailedDelivery(ID, "Client absent"))
                    .isInstanceOf(ConflictException.class);
        }
        if (from != OrderStatus.CONFIRMED) {
            assertThat(order.getStatus()).isEqualTo(from);
            verifyNoInteractions(eventProducer);
        }
    }

    @Test
    @DisplayName("Raison de M4 tres longue (500 caracteres) : coupee a la taille de la colonne notes")
    void longFailureReasonFitsInTheColumn() {
        order.setStatus(OrderStatus.CONFIRMED);

        service.cancelAfterFailedDelivery(ID, "x".repeat(500));

        assertThat(order.getNotes()).hasSize(255);
    }

    // ---------- visibilite par marchand ----------

    @Test
    @DisplayName("Un marchand ouvre sa commande ; celle d'un autre repond 404")
    void aMerchantOnlyReadsItsOwnOrder() {
        assertThat(service.getById(ID, Optional.of("mrc_007")).id()).isEqualTo(ID);
        assertThat(service.getById(ID, Optional.empty()).id()).isEqualTo(ID);   // personnel : pas de limite

        assertThatThrownBy(() -> service.getById(ID, Optional.of("mrc_008"))).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getHistory(ID, Optional.of("mrc_008"))).isInstanceOf(ResourceNotFoundException.class);
    }

    // ---------- creation ----------

    private static OrderRequest request(String externalId, String source) {
        return new OrderRequest(externalId, source, "mrc_007",
                new CustomerRequest("Amira", "+21620111222", "5 rue Test", "Tunis"),
                List.of(new OrderItemRequest("prd_1", "HOOD-BLK-M", 2, new BigDecimal("34.50"), new BigDecimal("59.00"))),
                null);
    }

    @Test
    @DisplayName("Saisie manuelle : a appeler, source MANUAL, total calcule")
    void manualOrderGetsItsDefaults() {
        OrderResponse created = service.create(request(null, null));

        assertThat(created.status()).isEqualTo(OrderStatus.PENDING_CALL);
        assertThat(created.source()).isEqualTo("MANUAL");
        assertThat(created.externalId()).startsWith("MAN-");
        assertThat(created.totalAmount()).isEqualByComparingTo("118.00");
    }

    @Test
    @DisplayName("Meme commande recue deux fois : refusee, rien n'est enregistre")
    void duplicateExternalOrderIsRefused() {
        when(orderRepository.existsBySourceAndExternalId("SHOPIFY", "SHP-1")).thenReturn(true);

        assertThatThrownBy(() -> service.create(request("SHP-1", "SHOPIFY"))).isInstanceOf(ConflictException.class);
        verify(orderRepository, never()).save(any());
        verifyNoInteractions(customerRepository);
    }
}
