package tn.esprit.autoloc.transactionservice.service;

import feign.FeignException;
import feign.Request;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.cloud.client.circuitbreaker.CircuitBreaker;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import tn.esprit.autoloc.transactionservice.client.OrderView;
import tn.esprit.autoloc.transactionservice.client.OrdersClient;
import tn.esprit.autoloc.transactionservice.client.ProductView;
import tn.esprit.autoloc.transactionservice.client.ProductsClient;
import tn.esprit.autoloc.transactionservice.dto.ParcelDeliveredEvent;
import tn.esprit.autoloc.transactionservice.enums.SettlementStatus;
import tn.esprit.autoloc.transactionservice.exception.DependencyUnavailableException;
import tn.esprit.autoloc.transactionservice.exception.OrderAlreadySettledException;
import tn.esprit.autoloc.transactionservice.exception.OrderNotFoundException;
import tn.esprit.autoloc.transactionservice.exception.OrderNotSettleableException;
import tn.esprit.autoloc.transactionservice.listener.ParcelDeliveredListener;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DeliveredOrderServiceTest {

    private static final BigDecimal COD = new BigDecimal("129.00");
    private static final Request REQUEST = Request.create(Request.HttpMethod.GET, "/", Map.of(), null, null, null);

    private final OrdersClient orders = mock(OrdersClient.class);
    private final ProductsClient products = mock(ProductsClient.class);
    private final SettlementService settlements = mock(SettlementService.class);
    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private DeliveredOrderService service;
    private ParcelDeliveredListener listener;

    @BeforeEach
    void setUp() {
        CircuitBreakerFactory<?, ?> factory = mock(CircuitBreakerFactory.class);
        when(factory.create(anyString())).thenReturn(new CircuitBreaker() {
            @Override
            public <T> T run(Supplier<T> call, Function<Throwable, T> fallback) {
                try {
                    return call.get();
                } catch (Exception failure) {
                    return fallback.apply(failure);
                }
            }
        });
        service = new DeliveredOrderService(orders, products, settlements, factory);
        listener = new ParcelDeliveredListener(service, rabbit);
    }

    @Test
    void usesTheOrderedVariantPriceTimesQuantity() {
        order("CONFIRMED", new OrderView.Item("P", "blue", 2));
        when(products.findProduct("P")).thenReturn(new ProductView("P", "sup_001", List.of(
                new ProductView.Variant("RED", new BigDecimal("10")), new ProductView.Variant("BLUE", new BigDecimal("32.5")))));

        service.settle(1L, COD, null);

        ArgumentCaptor<SettlementCommand> command = ArgumentCaptor.forClass(SettlementCommand.class);
        verify(settlements).settle(command.capture());
        assertEquals("mrc_007", command.getValue().merchantId());
        assertEquals(List.of(new SettlementCommand.SupplierShare("sup_001", new BigDecimal("65.0"))),
                command.getValue().suppliers());
    }

    @Test
    void refusesUnknownCancelledOrAmbiguousOrders() {
        when(orders.findOrder(1L)).thenThrow(new FeignException.NotFound("", REQUEST, null, null));
        assertThrows(OrderNotFoundException.class, () -> service.settle(1L, COD, null));

        order("CANCELLED", new OrderView.Item("P", null, 1));
        assertThrows(OrderNotSettleableException.class, () -> service.settle(1L, COD, null));

        order("CONFIRMED", new OrderView.Item("P", null, 1));
        when(products.findProduct("P")).thenReturn(new ProductView("P", "sup_001", List.of(
                new ProductView.Variant("A", BigDecimal.ONE), new ProductView.Variant("B", BigDecimal.TEN))));
        assertThrows(OrderNotSettleableException.class, () -> service.settle(1L, COD, null));
        verify(settlements, never()).settle(any());
    }

    @Test
    void alreadySettledOrderCallsNobody() {
        when(settlements.checkSettlementStatus(1L)).thenReturn(Optional.of(SettlementStatus.PROCESSED));

        assertThrows(OrderAlreadySettledException.class, () -> service.settle(1L, COD, null));
        listener.onParcelDelivered(event());

        verifyNoInteractions(orders, products, rabbit);
    }

    @Test
    void m1DownKeepsTheMessageInTheRetryQueueWithoutCreditingAnyone() {
        order("CONFIRMED", new OrderView.Item("P", "S", 1));
        when(products.findProduct("P")).thenThrow(new FeignException.ServiceUnavailable("down", REQUEST, null, null));

        assertThrows(DependencyUnavailableException.class, () -> service.settle(1L, COD, null));
        ParcelDeliveredEvent event = event();
        listener.onParcelDelivered(event);

        verify(rabbit).convertAndSend("", "dropflow.parcels.delivered.retry", event);
        verify(settlements, never()).settle(any());
    }

    @Test
    void incompleteMessageIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> listener.onParcelDelivered(
                new ParcelDeliveredEvent("PARCEL_DELIVERED", null, null, COD, null)));
    }

    private void order(String status, OrderView.Item... items) {
        org.mockito.Mockito.doReturn(new OrderView(1L, "mrc_007", status, List.of(items))).when(orders).findOrder(1L);
    }

    private static ParcelDeliveredEvent event() {
        return new ParcelDeliveredEvent("PARCEL_DELIVERED", 1L, "TRK", COD, Instant.now());
    }
}
