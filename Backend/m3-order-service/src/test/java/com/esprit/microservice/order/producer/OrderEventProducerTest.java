package com.esprit.microservice.order.producer;

import com.esprit.microservice.order.entity.Order;
import com.esprit.microservice.order.entity.OrderItem;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

// Le message envoye a M4 : son format est un contrat (m4.md, section 6.1)
class OrderEventProducerTest {

    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    @DisplayName("ORDER_CONFIRMED contient tous les articles, avec leur quantite")
    void confirmedEventCarriesEveryItem() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        Order order = new Order();
        order.setId(1042L);
        order.setMerchantId("mrc_007");
        order.setTotalAmount(new BigDecimal("129.00"));
        order.addItem(new OrderItem("prd_901", "TSHIRT-L", 2, new BigDecimal("20.00"), new BigDecimal("50.00")));
        order.addItem(new OrderItem("prd_201", "MUG-BLK", 1, new BigDecimal("10.00"), new BigDecimal("29.00")));

        new OrderEventProducer(rabbitTemplate).publishOrderConfirmed(order);

        ArgumentCaptor<Object> sent = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate).convertAndSend(eq("dropflow.events.topic"), eq("orders.confirmed"), sent.capture(),
                any(MessagePostProcessor.class));
        JsonNode json = JSON.valueToTree(sent.getValue());
        assertThat(json.path("items")).hasSize(2);
        assertThat(json.path("items").get(0).toString())
                .isEqualTo("{\"productId\":\"prd_901\",\"variantSku\":\"TSHIRT-L\",\"quantity\":2}");
        assertThat(json.path("items").get(1).toString())
                .isEqualTo("{\"productId\":\"prd_201\",\"variantSku\":\"MUG-BLK\",\"quantity\":1}");
        // Les anciens champs restent : M7 et les anciens lecteurs ne changent pas
        assertThat(json.path("orderId").asText()).isEqualTo("1042");
        assertThat(json.path("productId").asText()).isEqualTo("prd_901");
        assertThat(json.path("variantSku").asText()).isEqualTo("TSHIRT-L");
    }
}
