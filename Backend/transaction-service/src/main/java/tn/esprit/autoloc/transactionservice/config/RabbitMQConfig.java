package tn.esprit.autoloc.transactionservice.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Qualifier;

@Configuration
public class RabbitMQConfig {

    public static final String ORDER_EXCHANGE = "dropflow.order.exchange";
    public static final String ORDER_QUEUE = "order.delivered.queue";
    public static final String ORDER_ROUTING_KEY = "order.delivered";
    public static final String DEAD_LETTER_EXCHANGE = "dropflow.order.dlx";
    public static final String DEAD_LETTER_QUEUE = "order.delivered.dlq";
    public static final String DEAD_LETTER_ROUTING_KEY = "order.delivered.dead";

    @Bean
    public DirectExchange orderExchange() {
        return new DirectExchange(ORDER_EXCHANGE, true, false);
    }

    @Bean
    public Queue orderDeliveredQueue() {
        return QueueBuilder.durable(ORDER_QUEUE)
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(DEAD_LETTER_ROUTING_KEY)
                .build();
    }

    @Bean
    public Binding orderDeliveredBinding(
            @Qualifier("orderDeliveredQueue") Queue orderDeliveredQueue,
            @Qualifier("orderExchange") DirectExchange orderExchange) {
        return BindingBuilder.bind(orderDeliveredQueue)
                .to(orderExchange)
                .with(ORDER_ROUTING_KEY);
    }

    @Bean
    public DirectExchange orderDeadLetterExchange() {
        return new DirectExchange(DEAD_LETTER_EXCHANGE, true, false);
    }

    @Bean
    public Queue orderDeliveredDeadLetterQueue() {
        return QueueBuilder.durable(DEAD_LETTER_QUEUE).build();
    }

    @Bean
    public Binding orderDeliveredDeadLetterBinding(
            @Qualifier("orderDeliveredDeadLetterQueue") Queue orderDeliveredDeadLetterQueue,
            @Qualifier("orderDeadLetterExchange") DirectExchange orderDeadLetterExchange) {
        return BindingBuilder.bind(orderDeliveredDeadLetterQueue)
                .to(orderDeadLetterExchange)
                .with(DEAD_LETTER_ROUTING_KEY);
    }

    @Bean
    public MessageConverter rabbitMessageConverter() {
        return new JacksonJsonMessageConverter("tn.esprit.autoloc.transactionservice.dto");
    }
}