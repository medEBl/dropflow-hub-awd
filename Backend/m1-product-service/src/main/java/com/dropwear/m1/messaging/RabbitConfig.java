package com.dropwear.m1.messaging;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.autoconfigure.amqp.RabbitTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.support.RetryTemplate;

/**
 * Topologie RabbitMQ de M1 (déclarée par RabbitAdmin au démarrage, idempotent) :
 *
 * <pre>
 *   dropflow.events.topic (topic, durable)
 *       | stock.low        --&gt; m7.stock.low         (consommée par M7)
 *       | orders.cancelled --&gt; m1.orders.cancelled  (consommée par M1)
 *   dropflow.events.dlx (direct, durable)
 *       | m1.orders.cancelled.dlq --&gt; m1.orders.cancelled.dlq
 *       | m7.stock.low.dlq        --&gt; m7.stock.low.dlq
 * </pre>
 *
 * Chaque file est durable et déclare le DLX comme « x-dead-letter-exchange » : un rejet sans remise en file
 * (basicNack requeue=false) aboutit toujours dans la DLQ correspondante.
 */
@Configuration
public class RabbitConfig {

    private static final Logger log = LoggerFactory.getLogger(RabbitConfig.class);

    @Bean
    TopicExchange dropflowEventsExchange(MessagingProperties properties) {
        return ExchangeBuilder.topicExchange(properties.getExchange()).durable(true).build();
    }

    @Bean
    DirectExchange dropflowDeadLetterExchange(MessagingProperties properties) {
        return ExchangeBuilder.directExchange(properties.getDeadLetterExchange()).durable(true).build();
    }

    @Bean
    Declarables m1Topology(MessagingProperties properties, TopicExchange dropflowEventsExchange,
                           DirectExchange dropflowDeadLetterExchange) {
        List<Declarable> declarables = new ArrayList<>();
        declarables.addAll(queueWithDeadLetter(properties.getQueues().getOrderCancelled(),
                properties.getRoutingKeys().getOrderCancelled(), dropflowEventsExchange, dropflowDeadLetterExchange));
        if (properties.isDeclareM7Queue()) {
            declarables.addAll(queueWithDeadLetter(properties.getQueues().getM7StockLowAlert(),
                    properties.getRoutingKeys().getStockLowAlert(), dropflowEventsExchange, dropflowDeadLetterExchange));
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
        Binding main = BindingBuilder.bind(queue).to(events).with(routingKey);
        Binding dead = BindingBuilder.bind(dlq).to(deadLetter).with(dlqName);
        return List.of(queue, dlq, main, dead);
    }

    /** Publication « mandatory » : un message non routable est retourné au producteur au lieu d'être perdu. */
    @Bean
    RabbitTemplateCustomizer m1RabbitTemplateCustomizer() {
        return template -> {
            template.setMandatory(true);
            template.setReturnsCallback(returned -> log.error(
                    "event=message_returned reason=unroutable replyCode={} replyText={} exchange={} routingKey={}",
                    returned.getReplyCode(), returned.getReplyText(), returned.getExchange(), returned.getRoutingKey()));
        };
    }

    /**
     * Conteneur des consommateurs : ACK MANUEL (l'accusé n'est envoyé qu'une fois l'opération métier terminée),
     * prefetch borné, aucune remise en file automatique en cas d'exception.
     */
    @Bean
    SimpleRabbitListenerContainerFactory m1ListenerContainerFactory(ConnectionFactory connectionFactory,
                                                                    MessagingProperties properties) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connectionFactory);
        factory.setAcknowledgeMode(AcknowledgeMode.MANUAL);
        factory.setPrefetchCount(properties.getConsumerPrefetch());
        factory.setConcurrentConsumers(properties.getConsumerConcurrency());
        factory.setMaxConcurrentConsumers(properties.getConsumerMaxConcurrency());
        factory.setDefaultRequeueRejected(false);
        // Le démarrage de M1 ne dépend pas de la disponibilité du broker : le conteneur se reconnecte seul.
        factory.setMissingQueuesFatal(false);
        return factory;
    }

    /** Politique de nouvelle tentative des consommateurs : backoff exponentiel, erreurs permanentes exclues. */
    @Bean
    RetryTemplate consumerRetryTemplate(MessagingProperties properties) {
        MessagingProperties.Retry retry = properties.getRetry();
        return RetryTemplate.builder()
                .maxAttempts(retry.getMaxAttempts())
                .exponentialBackoff(retry.getInitialInterval(), retry.getMultiplier(), retry.getMaxInterval())
                .notRetryOn(InvalidMessageException.class)
                .notRetryOn(PermanentProcessingException.class)
                .traversingCauses()
                .build();
    }
}
