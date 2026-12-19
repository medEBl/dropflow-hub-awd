package com.dropwear.m1.messaging.consumer;

import com.rabbitmq.client.Channel;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import com.dropwear.m1.messaging.MessagingProperties;
import com.dropwear.m1.messaging.event.OrderCancelledEvent;
import com.dropwear.m1.service.OrderCancellationService;

/**
 * Consommateur de ORDER_CANCELLED (publié par M3). La file et son binding sont déclarés dans
 * {@code RabbitConfig} ; le conteneur « m1ListenerContainerFactory » est en ACK MANUEL.
 */
@Component
public class OrderCancelledListener {

    private final IdempotentEventConsumer consumer;
    private final OrderCancellationService orderCancellationService;
    private final MessagingProperties properties;

    public OrderCancelledListener(IdempotentEventConsumer consumer, OrderCancellationService orderCancellationService,
                                  MessagingProperties properties) {
        this.consumer = consumer;
        this.orderCancellationService = orderCancellationService;
        this.properties = properties;
    }

    @RabbitListener(queues = "#{@messagingProperties.queues.orderCancelled}", containerFactory = "m1ListenerContainerFactory")
    public void onMessage(Message message, Channel channel) {
        consumer.consume(message, channel, properties.getQueues().getOrderCancelled(), OrderCancelledEvent.NAME,
                OrderCancelledEvent.class, orderCancellationService::handle);
    }
}
