package com.dropflow.logistics.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * Topologie RabbitMQ de M4, selon la convention de l'équipe (Documentation/contracts/m3.md et m6.md, section 7) :
 * - un exchange TOPIC commun "dropflow.events.topic" (le même que M1, M2, M3, M5, M6 et M7) :
 *   chaque service publie avec une routing key, chaque consommateur lie SA file durable aux clés qui l'intéressent ;
 * - files consommées par M4, nommées m4.&lt;clé&gt; :
 *     m4.orders.confirmed   (clé orders.confirmed, publiée par M3 ; M3 déclare aussi cette file)
 *     m4.exchange.approved  (clé exchange.approved, publiée par M6 ; M6 ne déclare rien, M4 la déclare)
 * - chaque file X a ses arguments x-dead-letter-exchange = dropflow.events.dlx et
 *   x-dead-letter-routing-key = X.dlq, et sa DLQ X.dlq. Ce sont EXACTEMENT les arguments de M3 :
 *   deux déclarations différentes d'une même file sont refusées par RabbitMQ (PRECONDITION_FAILED).
 *   Un message refusé (NACK sans requeue) part donc tout seul dans X.dlq : il n'est ni perdu ni rejoué en boucle.
 */
@Configuration
public class RabbitMQConfig {

    // Exchange commun à toute la plateforme
    public static final String EVENTS_EXCHANGE = "dropflow.events.topic";

    // Files consommées par M4
    public static final String ORDER_CONFIRMED_QUEUE = "m4.orders.confirmed";
    public static final String EXCHANGE_APPROVED_QUEUE = "m4.exchange.approved";

    // Routing keys écoutées (publiées par M3 et M6)
    public static final String RK_ORDER_CONFIRMED = "orders.confirmed";
    public static final String RK_EXCHANGE_APPROVED = "exchange.approved";

    // Routing keys publiées par M4 (M5 lie dropflow.parcels.delivered à shipment.delivered, M7 lie m7.shipments à shipment.#)
    public static final String RK_SHIPMENT_DELIVERED = "shipment.delivered";
    public static final String RK_SHIPMENT_FAILED = "shipment.failed";
    public static final String RK_SHIPMENT_STATUS_UPDATED = "shipment.status.updated";

    // Dead-letter : exchange direct commun, une DLQ "<file>.dlq" par file
    public static final String DEAD_LETTER_EXCHANGE = "dropflow.events.dlx";
    public static final String DLQ_SUFFIX = ".dlq";

    @Bean
    public TopicExchange eventsExchange() {
        return ExchangeBuilder.topicExchange(EVENTS_EXCHANGE).durable(true).build();
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return ExchangeBuilder.directExchange(DEAD_LETTER_EXCHANGE).durable(true).build();
    }

    @Bean
    public Declarables m4Queues(TopicExchange eventsExchange, DirectExchange deadLetterExchange) {
        Declarables orders = queueWithDeadLetter(ORDER_CONFIRMED_QUEUE, RK_ORDER_CONFIRMED, eventsExchange, deadLetterExchange);
        Declarables exchanges = queueWithDeadLetter(EXCHANGE_APPROVED_QUEUE, RK_EXCHANGE_APPROVED, eventsExchange, deadLetterExchange);
        List<Declarable> all = new ArrayList<>(orders.getDeclarables());
        all.addAll(exchanges.getDeclarables());
        return new Declarables(all);
    }

    /** Une file durable + sa DLQ, déclarées comme M3 (mêmes arguments). */
    private static Declarables queueWithDeadLetter(String queueName, String routingKey,
                                                   TopicExchange events, DirectExchange deadLetter) {
        String dlqName = queueName + DLQ_SUFFIX;
        Queue queue = QueueBuilder.durable(queueName)
                .deadLetterExchange(deadLetter.getName())
                .deadLetterRoutingKey(dlqName)
                .build();
        Queue dlq = QueueBuilder.durable(dlqName).build();
        return new Declarables(queue, dlq,
                BindingBuilder.bind(queue).to(events).with(routingKey),
                BindingBuilder.bind(dlq).to(deadLetter).with(dlqName));
    }

    /**
     * Messages en JSON. Le type Java est déduit du paramètre de la méthode @RabbitListener, jamais d'un en-tête :
     * M6 envoie __TypeId__ = "EXCHANGE_APPROVED" (pas un nom de classe) et M3 n'en envoie pas.
     */
    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter(objectMapper);
        DefaultJackson2JavaTypeMapper typeMapper = new DefaultJackson2JavaTypeMapper();
        typeMapper.setTypePrecedence(Jackson2JavaTypeMapper.TypePrecedence.INFERRED);
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }
}
