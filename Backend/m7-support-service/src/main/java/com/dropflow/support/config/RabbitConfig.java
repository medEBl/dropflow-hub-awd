package com.dropflow.support.config;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * M7 only listens. Every queue is durable and has its own dead-letter queue ({@code <queue>.dlq}), with exactly the
 * arguments used by M1, M2 and M3: RabbitMQ refuses to declare the same queue twice with different arguments.
 */
@Configuration
public class RabbitConfig {

    @Bean
    public Declarables m7Topology() {
        TopicExchange events = new TopicExchange(EventQueues.EXCHANGE, true, false);
        DirectExchange deadLetter = new DirectExchange(EventQueues.DEAD_LETTER_EXCHANGE, true, false);

        List<Declarable> all = new ArrayList<>(List.of(events, deadLetter));
        EventQueues.BINDINGS.forEach((queueName, routingKey) -> {
            String dlqName = queueName + ".dlq";
            Queue queue = QueueBuilder.durable(queueName)
                    .deadLetterExchange(EventQueues.DEAD_LETTER_EXCHANGE)
                    .deadLetterRoutingKey(dlqName)
                    .build();
            Queue dlq = QueueBuilder.durable(dlqName).build();
            all.add(queue);
            all.add(dlq);
            all.add(BindingBuilder.bind(queue).to(events).with(routingKey));
            all.add(BindingBuilder.bind(dlq).to(deadLetter).with(dlqName));
        });
        return new Declarables(all);
    }
}
