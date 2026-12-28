package tn.esprit.autoloc.transactionservice.config;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import tn.esprit.autoloc.transactionservice.dto.OrderDeliveredEvent;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

class RabbitMQConfigTest {

    @Test
    void declaresDurableOrderAndDeadLetterTopologyAndJsonConverter() {
        RabbitMQConfig config = new RabbitMQConfig();
        DirectExchange orderExchange = config.orderExchange();
        Queue orderQueue = config.orderDeliveredQueue();
        DirectExchange deadLetterExchange = config.orderDeadLetterExchange();
        Queue deadLetterQueue = config.orderDeliveredDeadLetterQueue();
        Binding orderBinding = config.orderDeliveredBinding(orderQueue, orderExchange);
        Binding deadLetterBinding = config.orderDeliveredDeadLetterBinding(deadLetterQueue, deadLetterExchange);

        assertTrue(orderExchange.isDurable());
        assertTrue(orderQueue.isDurable());
        assertEquals(RabbitMQConfig.DEAD_LETTER_EXCHANGE,
                orderQueue.getArguments().get("x-dead-letter-exchange"));
        assertEquals(RabbitMQConfig.DEAD_LETTER_ROUTING_KEY,
                orderQueue.getArguments().get("x-dead-letter-routing-key"));
        assertTrue(deadLetterExchange.isDurable());
        assertTrue(deadLetterQueue.isDurable());
        assertEquals(RabbitMQConfig.ORDER_ROUTING_KEY, orderBinding.getRoutingKey());
        assertEquals(RabbitMQConfig.DEAD_LETTER_ROUTING_KEY, deadLetterBinding.getRoutingKey());

        MessageConverter converter = config.rabbitMessageConverter();
        assertInstanceOf(JacksonJsonMessageConverter.class, converter);
        OrderDeliveredEvent event = new OrderDeliveredEvent(
                1L, 2L, 3L, new BigDecimal("20.00"), new BigDecimal("50.00"), "DELIVERED");
        var message = converter.toMessage(event, new org.springframework.amqp.core.MessageProperties());
        OrderDeliveredEvent decoded = (OrderDeliveredEvent) converter.fromMessage(message);
        assertEquals(event.getOrderId(), decoded.getOrderId());
        assertEquals(event.getSupplierPrice(), decoded.getSupplierPrice());
    }

    @Test
    void configuresRetriesBeforeRejectedMessagesAreDeadLettered() throws IOException {
        Properties properties = new Properties();
        try (var stream = getClass().getClassLoader().getResourceAsStream("application.properties")) {
            assertNotNull(stream);
            properties.load(stream);
        }

        assertEquals("simple", properties.getProperty("spring.rabbitmq.listener.type"));
        assertEquals("true", properties.getProperty("spring.rabbitmq.listener.simple.retry.enabled"));
        assertEquals("3", properties.getProperty("spring.rabbitmq.listener.simple.retry.max-attempts"));
        assertEquals("auto", properties.getProperty("spring.rabbitmq.listener.simple.acknowledge-mode"));
        assertEquals("false", properties.getProperty("spring.rabbitmq.listener.simple.default-requeue-rejected"));
        assertNotNull(properties.getProperty("spring.rabbitmq.password"));
        assertFalse(properties.getProperty("spring.rabbitmq.password").isBlank());
        assertEquals("${RABBITMQ_VIRTUAL_HOST:/}", properties.getProperty("spring.rabbitmq.virtual-host"));
    }
}
