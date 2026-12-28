package com.esprit.microservice.order.consumer;

import com.esprit.microservice.order.dto.OrderResponse;
import com.esprit.microservice.order.enums.OrderStatus;
import com.esprit.microservice.order.event.ExternalOrderImportedEvent;
import com.esprit.microservice.order.exception.ConflictException;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// Import des commandes de M2 : le message JSON est lu comme en vrai, mais sans RabbitMQ
@ExtendWith(MockitoExtension.class)
class OrderImportedConsumerTest {

    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule());

    // Format de M2 (EXTERNAL_ORDER_IMPORTED), avec un champ inconnu de M3
    private static final String MESSAGE = """
            {"eventId":"evt_1","event":"EXTERNAL_ORDER_IMPORTED","source":"M2","shopId":"shp_1","merchantId":"mrc_007",
             "platform":"SHOPIFY","externalOrderId":"SHP-1","customerName":"Amira","customerPhone":"+21620111222",
             "totalAmount":118.0,"timestamp":"2026-12-28T10:00:00Z","newFieldFromM2":"ignored",
             "lines":[{"sku":"HOOD-BLK-M","productId":"prd_1","quantity":2,"unitPrice":59.0}]}""";

    @Mock private OrderService orderService;
    @InjectMocks private OrderImportedConsumer consumer;

    private static ExternalOrderImportedEvent read(String json) throws Exception {
        return JSON.readValue(json, ExternalOrderImportedEvent.class);
    }

    @Test
    @DisplayName("Message valide : la commande est creee")
    void validMessageCreatesTheOrder() throws Exception {
        when(orderService.createFromImport(any())).thenReturn(new OrderResponse(1L, "SHP-1", "SHOPIFY", "mrc_007",
                OrderStatus.PENDING_CALL, null, null, null, null, null, null, null, null));
        ExternalOrderImportedEvent event = read(MESSAGE);

        consumer.onOrderImported(event);

        verify(orderService).createFromImport(event);
    }

    @Test
    @DisplayName("Doublon : ignore sans erreur, le message quitte la file")
    void duplicateIsAcknowledged() throws Exception {
        when(orderService.createFromImport(any())).thenThrow(new ConflictException("existe deja"));
        ExternalOrderImportedEvent event = read(MESSAGE);

        assertThatCode(() -> consumer.onOrderImported(event)).doesNotThrowAnyException();
    }

    // Chaque ligne casse une seule regle du message valide
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            "event":"EXTERNAL_ORDER_IMPORTED" | "event":"AUTRE"
            "externalOrderId":"SHP-1"         | "externalOrderId":""
            "customerPhone":"+21620111222"    | "customerPhone":null
            "totalAmount":118.0               | "totalAmount":-1
            "sku":"HOOD-BLK-M"                | "sku":""
            "quantity":2                      | "quantity":0
            "unitPrice":59.0                  | "unitPrice":null
            """)
    @DisplayName("Message invalide : rejete tout de suite vers la DLQ, aucune commande creee")
    void invalidMessageGoesToTheDlq(String valid, String broken) throws Exception {
        assertThat(MESSAGE).contains(valid);
        ExternalOrderImportedEvent event = read(MESSAGE.replace(valid, broken));

        assertThatThrownBy(() -> consumer.onOrderImported(event)).isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verifyNoInteractions(orderService);
    }

    @Test
    @DisplayName("Sans merchantId, le marchand est la boutique (shopId)")
    void merchantFallsBackToTheShop() throws Exception {
        assertThat(read(MESSAGE).merchant()).isEqualTo("mrc_007");
        assertThat(read(MESSAGE.replace("\"merchantId\":\"mrc_007\",", "")).merchant()).isEqualTo("shp_1");
    }
}
