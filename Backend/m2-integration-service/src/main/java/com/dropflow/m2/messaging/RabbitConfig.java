package com.dropflow.m2.messaging;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.amqp.RabbitTemplateCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Topologie RabbitMQ de M2, mêmes conventions que M1 (RabbitConfig de m1-product-service) :
 *
 *   dropflow.events.topic ─webhooks.received──▶ m2.webhooks.received      (+ .dlq)   consommée par M2
 *                         ─orders.imported────▶ m3.orders.imported        (+ .dlq)   consommée par M3
 *                         ─webhooks.sync-failed▶ m7.webhooks.sync-failed  (+ .dlq)   consommée par M7
 *
 * Files durables avec x-dead-letter-exchange = dropflow.events.dlx et x-dead-letter-routing-key = &lt;file&gt;.dlq.
 */
@Configuration
@EnableConfigurationProperties(MessagingProperties.class)
public class RabbitConfig {

    private static final Logger log = LoggerFactory.getLogger(RabbitConfig.class);

    @Bean
    TopicExchange dropflowEventsExchange(MessagingProperties properties) {
        return ExchangeBuilder.topicExchange(properties.exchange()).durable(true).build();
    }

    @Bean
    DirectExchange dropflowDeadLetterExchange(MessagingProperties properties) {
        return ExchangeBuilder.directExchange(properties.deadLetterExchange()).durable(true).build();
    }

    @Bean
    Declarables m2Topology(MessagingProperties properties, TopicExchange dropflowEventsExchange,
                           DirectExchange dropflowDeadLetterExchange) {
        List<Declarable> declarables = new ArrayList<>(queueWithDeadLetter(properties.queues().webhookReceived(),
                properties.routingKeys().webhookReceived(), dropflowEventsExchange, dropflowDeadLetterExchange));
        if (properties.declarePeerQueues()) {
            declarables.addAll(queueWithDeadLetter(properties.queues().m3OrderImported(),
                    properties.routingKeys().orderImported(), dropflowEventsExchange, dropflowDeadLetterExchange));
            declarables.addAll(queueWithDeadLetter(properties.queues().m7SyncFailed(),
                    properties.routingKeys().syncFailed(), dropflowEventsExchange, dropflowDeadLetterExchange));
        }
        return new Declarables(declarables);
    }

    private static List<Declarable> queueWithDeadLetter(String queueName, String routingKey, TopicExchange events,
                                                        DirectExchange deadLetter) {
        String dlqName = MessagingProperties.deadLetterQueueOf(queueName);
        Queue queue = QueueBuilder.durable(queueName)
                .deadLetterExchange(deadLetter.getName())
                .deadLetterRoutingKey(dlqName)
                .build();
        Queue dlq = QueueBuilder.durable(dlqName).build();
        return List.of(queue, dlq,
                BindingBuilder.bind(queue).to(events).with(routingKey),
                BindingBuilder.bind(dlq).to(deadLetter).with(dlqName));
    }

    /** Publication « mandatory » : un message non routable revient au producteur au lieu d'être perdu. */
    @Bean
    RabbitTemplateCustomizer m2RabbitTemplateCustomizer() {
        return template -> {
            template.setMandatory(true);
            template.setReturnsCallback(returned -> log.error(
                    "event=message_returned reason=unroutable replyCode={} replyText={} exchange={} routingKey={}",
                    returned.getReplyCode(), returned.getReplyText(), returned.getExchange(), returned.getRoutingKey()));
        };
    }

    /** Lecture des messages JSON : le type vient du paramètre du listener, pas d'un en-tête Java. */
    @Bean
    MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }
}
