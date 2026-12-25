package tn.esprit.autoloc.transactionservice.listener;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tn.esprit.autoloc.transactionservice.dto.OrderDeliveredEvent;
import tn.esprit.autoloc.transactionservice.dto.SettlementRequestDTO;
import tn.esprit.autoloc.transactionservice.exception.OrderAlreadySettledException;
import tn.esprit.autoloc.transactionservice.service.SettlementService;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderDeliveredListenerTest {

    @Mock
    private SettlementService settlementService;

    @Test
    void mapsDeliveredEventToSettlementRequest() {
        OrderDeliveredListener listener = new OrderDeliveredListener(settlementService);
        OrderDeliveredEvent event = new OrderDeliveredEvent(
                101L, 202L, 303L, new BigDecimal("20.00"), new BigDecimal("50.00"), "dElIvErEd");

        listener.handleOrderDelivered(event);

        ArgumentCaptor<SettlementRequestDTO> request = ArgumentCaptor.forClass(SettlementRequestDTO.class);
        verify(settlementService).processSettlement(request.capture());
        org.junit.jupiter.api.Assertions.assertEquals(101L, request.getValue().getOrderId());
        org.junit.jupiter.api.Assertions.assertEquals(202L, request.getValue().getSupplierId());
        org.junit.jupiter.api.Assertions.assertEquals(303L, request.getValue().getMerchantId());
        org.junit.jupiter.api.Assertions.assertEquals(new BigDecimal("20.00"), request.getValue().getSupplierPrice());
        org.junit.jupiter.api.Assertions.assertEquals(new BigDecimal("50.00"), request.getValue().getSellingPrice());
        org.junit.jupiter.api.Assertions.assertEquals("dElIvErEd", request.getValue().getOrderStatus());
    }

    @Test
    void rejectsNullOrUndeliveredEventsAndPropagatesSettlementFailures() {
        OrderDeliveredListener listener = new OrderDeliveredListener(settlementService);
        assertThrows(IllegalArgumentException.class, () -> listener.handleOrderDelivered(null));
        assertThrows(IllegalArgumentException.class, () -> listener.handleOrderDelivered(
                new OrderDeliveredEvent(1L, 2L, 3L, BigDecimal.TEN, BigDecimal.TEN, "PENDING")));
        verifyNoInteractions(settlementService);

        OrderDeliveredEvent delivered = new OrderDeliveredEvent(
                1L, 2L, 3L, BigDecimal.TEN, BigDecimal.TEN, "DELIVERED");
        doThrow(new IllegalStateException("settlement failed"))
                .when(settlementService).processSettlement(any(SettlementRequestDTO.class));

        assertThrows(IllegalStateException.class, () -> listener.handleOrderDelivered(delivered));
    }

    @Test
    void acknowledgesExpectedDuplicateSettlementWithoutRetryingIt() {
        OrderDeliveredListener listener = new OrderDeliveredListener(settlementService);
        OrderDeliveredEvent event = new OrderDeliveredEvent(
                1L, 2L, 3L, BigDecimal.TEN, BigDecimal.TEN, "DELIVERED");
        doThrow(new OrderAlreadySettledException("duplicate"))
                .when(settlementService).processSettlement(any(SettlementRequestDTO.class));

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> listener.handleOrderDelivered(event));
        verify(settlementService).processSettlement(any(SettlementRequestDTO.class));
    }
}
