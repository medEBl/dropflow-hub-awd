package com.esprit.microservice.order.consumer;

import com.esprit.microservice.order.event.ParcelDeliveredEvent;
import com.esprit.microservice.order.event.ShipmentFailedEvent;
import com.esprit.microservice.order.exception.ConflictException;
import com.esprit.microservice.order.exception.ResourceNotFoundException;
import com.esprit.microservice.order.service.OrderService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// Messages de M4 (m4.md, section 6.3) : le JSON est lu comme en vrai, mais sans RabbitMQ
@ExtendWith(MockitoExtension.class)
class ShipmentEventConsumerTest {

    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule());

    private static final String DELIVERED = """
            {"event":"PARCEL_DELIVERED","orderId":42,"trackingNumber":"TN-994812","codCollected":118.00,
             "deliveredAt":"2026-12-28T16:40:00Z","newFieldFromM4":"ignored"}""";
    private static final String FAILED = """
            {"event":"SHIPMENT_STATUS_UPDATED","source":"M4","parcelId":88,"orderId":42,"trackingNumber":"TN-994812",
             "status":"FAILED","reason":"Client absent","timestamp":"2026-12-28T12:00:00Z","newFieldFromM4":"ignored"}""";

    @Mock private OrderService orderService;
    @InjectMocks private ShipmentEventConsumer consumer;

    private void delivered(String json) throws Exception {
        consumer.onParcelDelivered(JSON.readValue(json, ParcelDeliveredEvent.class));
    }

    private void failed(String json) throws Exception {
        consumer.onShipmentFailed(JSON.readValue(json, ShipmentFailedEvent.class));
    }

    @Test
    @DisplayName("Colis livre : la commande est cloturee")
    void deliveredParcelClosesTheOrder() throws Exception {
        when(orderService.closeDelivered(42L)).thenReturn(true);

        delivered(DELIVERED);

        verify(orderService).closeDelivered(42L);
    }

    @Test
    @DisplayName("Livraison echouee : la commande est annulee avec la raison de M4")
    void failedShipmentCancelsTheOrder() throws Exception {
        when(orderService.cancelAfterFailedDelivery(42L, "Client absent")).thenReturn(true);

        failed(FAILED);

        verify(orderService).cancelAfterFailedDelivery(42L, "Client absent");
    }

    @Test
    @DisplayName("Rien a changer (doublon, colis de remplacement) : le message quitte la file sans erreur")
    void nothingToDoIsAcknowledged() {
        when(orderService.closeDelivered(42L)).thenReturn(false);
        when(orderService.cancelAfterFailedDelivery(42L, "Client absent")).thenReturn(false);

        assertThatCode(() -> delivered(DELIVERED)).doesNotThrowAnyException();
        assertThatCode(() -> failed(FAILED)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Statut impossible ou commande inconnue : DLQ, sans nouvel essai")
    void impossibleMessageGoesToTheDlq() {
        when(orderService.closeDelivered(42L)).thenThrow(new ConflictException("statut CANCELLED"));
        when(orderService.cancelAfterFailedDelivery(42L, "Client absent")).thenThrow(new ResourceNotFoundException("introuvable"));

        assertThatThrownBy(() -> delivered(DELIVERED)).isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> failed(FAILED)).isInstanceOf(AmqpRejectAndDontRequeueException.class);
    }

    @Test
    @DisplayName("Panne technique (MySQL arrete) : l'erreur remonte, Spring reessaiera")
    void technicalErrorIsRetried() {
        when(orderService.closeDelivered(42L)).thenThrow(new IllegalStateException("MySQL arrete"));

        assertThatThrownBy(() -> delivered(DELIVERED)).isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            "orderId":42               | "orderId":null
            "event":"PARCEL_DELIVERED" | "event":"AUTRE"
            """)
    @DisplayName("Livraison invalide : DLQ, aucune commande touchee")
    void invalidDeliveryIsRejected(String valid, String broken) {
        assertThat(DELIVERED).contains(valid);

        assertThatThrownBy(() -> delivered(DELIVERED.replace(valid, broken)))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verifyNoInteractions(orderService);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            "orderId":42                      | "orderId":null
            "event":"SHIPMENT_STATUS_UPDATED" | "event":"AUTRE"
            "status":"FAILED"                 | "status":"IN_TRANSIT"
            """)
    @DisplayName("Echec invalide : DLQ, aucune commande annulee")
    void invalidFailureIsRejected(String valid, String broken) {
        assertThat(FAILED).contains(valid);

        assertThatThrownBy(() -> failed(FAILED.replace(valid, broken)))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verifyNoInteractions(orderService);
    }
}
