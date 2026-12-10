package com.dropflow.logistics.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Topologie RabbitMQ de M4 (slide 15) :
 * - un exchange TOPIC commun "dropflow.events" : chaque service publie avec une routing key,
 *   chaque consommateur lie SA propre file durable aux clés qui l'intéressent ;
 * - M4 déclare uniquement SES files (ORDER_CONFIRMED et EXCHANGE_APPROVED) ;
 * - un message en erreur est republié dans la dead-letter queue de M4 (dropflow.logistics.dlq, via le
 *   dead-letter exchange dropflow.events.dlx, comme M1) au lieu d'être perdu ou rejoué à l'infini.
 * Les files consommées sont des files durables SIMPLES (sans argument x-dead-letter-*) : M3 déclare aussi
 * dropflow.orders.confirmed de cette façon, et RabbitMQ refuse deux déclarations différentes d'une même file
 * (PRECONDITION_FAILED). La DLQ est donc gérée par le consommateur (LogisticsEventConsumer).
 */
@Configuration
public class RabbitMQConfig {

    // Exchange commun à toute la plateforme
    public static final String EVENTS_EXCHANGE = "dropflow.events";

    // Files consommées par M4
    public static final String ORDER_CONFIRMED_QUEUE = "dropflow.orders.confirmed";
    public static final String EXCHANGE_APPROVED_QUEUE = "dropflow.exchanges.approved";

    // Routing keys écoutées (publiées par M3 et M6)
    public static final String RK_ORDER_CONFIRMED = "order.confirmed";
    public static final String RK_EXCHANGE_APPROVED = "exchange.approved";

    // Routing keys publiées par M4 (M5 lie dropflow.parcels.delivered à shipment.delivered, M7 lie "#")
    public static final String RK_SHIPMENT_DELIVERED = "shipment.delivered";
    public static final String RK_SHIPMENT_FAILED = "shipment.failed";
    public static final String RK_SHIPMENT_STATUS_UPDATED = "shipment.status.updated";

    // Dead-letter
    public static final String DEAD_LETTER_EXCHANGE = "dropflow.events.dlx";
    public static final String DEAD_LETTER_QUEUE = "dropflow.logistics.dlq";

    @Bean
    public TopicExchange eventsExchange() {
        return ExchangeBuilder.topicExchange(EVENTS_EXCHANGE).durable(true).build();
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return ExchangeBuilder.directExchange(DEAD_LETTER_EXCHANGE).durable(true).build();
    }

    @Bean
    public Queue deadLetterQueue() {
        return QueueBuilder.durable(DEAD_LETTER_QUEUE).build();
    }

    @Bean
    public Binding deadLetterBinding() {
        return BindingBuilder.bind(deadLetterQueue()).to(deadLetterExchange()).with(DEAD_LETTER_QUEUE);
    }

    @Bean
    public Queue orderConfirmedQueue() {
        return QueueBuilder.durable(ORDER_CONFIRMED_QUEUE).build();
    }

    @Bean
    public Binding orderConfirmedBinding() {
        return BindingBuilder.bind(orderConfirmedQueue()).to(eventsExchange()).with(RK_ORDER_CONFIRMED);
    }

    @Bean
    public Queue exchangeApprovedQueue() {
        return QueueBuilder.durable(EXCHANGE_APPROVED_QUEUE).build();
    }

    @Bean
    public Binding exchangeApprovedBinding() {
        return BindingBuilder.bind(exchangeApprovedQueue()).to(eventsExchange()).with(RK_EXCHANGE_APPROVED);
    }

    /** Messages en JSON (et non en sérialisation Java) : lisibles par tous les services, quel que soit le langage. */
    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }
}
