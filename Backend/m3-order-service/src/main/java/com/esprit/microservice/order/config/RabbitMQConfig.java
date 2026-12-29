package com.esprit.microservice.order.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConversionException;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.amqp.RabbitRetryTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.policy.SimpleRetryPolicy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// RabbitMQ selon la convention de l'equipe (la meme que M1 et M2) :
//   exchange topic "dropflow.events.topic", cles "orders.*",
//   chaque file a sa DLQ "<file>.dlq" sur l'exchange direct "dropflow.events.dlx" (messages refuses, jamais perdus).
// Regle de l'equipe : celui qui PUBLIE declare aussi la file du destinataire, pour ne rien perdre
// tant que le destinataire n'est pas demarre (M2 declare m3.orders.imported, M1 declare m7.stock.low...).
// Les arguments doivent etre exactement ceux de M1 et M2, sinon RabbitMQ refuse (PRECONDITION_FAILED).
@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE = "dropflow.events.topic";
    public static final String DEAD_LETTER_EXCHANGE = "dropflow.events.dlx";

    // M2 -> M3 : EXTERNAL_ORDER_IMPORTED (file que M3 CONSOMME, declaree aussi par M2)
    public static final String ORDER_IMPORTED_KEY = "orders.imported";
    public static final String ORDERS_IMPORTED_QUEUE = "m3.orders.imported";

    // M4 -> M3 : resultat de la livraison (files que M3 CONSOMME ; M4 ne les declare pas)
    public static final String SHIPMENT_DELIVERED_KEY = "shipment.delivered";   // colis livre -> CLOSED
    public static final String SHIPMENT_DELIVERED_QUEUE = "m3.shipment.delivered";
    public static final String SHIPMENT_FAILED_KEY = "shipment.failed";         // echec -> CANCELLED
    public static final String SHIPMENT_FAILED_QUEUE = "m3.shipment.failed";

    // M3 -> autres : cles sur lesquelles M3 PUBLIE
    public static final String ORDER_CONFIRMED_KEY = "orders.confirmed";   // M4 (livraison), M7 (notifications)
    public static final String ORDER_CANCELLED_KEY = "orders.cancelled";   // M1 (remise en stock), M7

    @Bean
    public TopicExchange dropflowExchange() {
        return new TopicExchange(EXCHANGE, true, false);            // durable, pas auto-supprime
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DEAD_LETTER_EXCHANGE, true, false);
    }

    // Toutes les files de M3 et des destinataires. Les noms des files de M4 et M7 sont des reglages
    // (application.properties) ; M4 et M7 utilisent bien ces noms.
    @Bean
    public Declarables m3Topology(TopicExchange dropflowExchange, DirectExchange deadLetterExchange,
                                  @Value("${dropflow.messaging.queues.m1-cancelled:m1.orders.cancelled}") String m1Cancelled,
                                  @Value("${dropflow.messaging.queues.m4-confirmed:m4.orders.confirmed}") String m4Confirmed,
                                  @Value("${dropflow.messaging.queues.m7-confirmed:m7.orders.confirmed}") String m7Confirmed,
                                  @Value("${dropflow.messaging.queues.m7-cancelled:m7.orders.cancelled}") String m7Cancelled) {
        List<Declarable> all = new ArrayList<>();
        all.addAll(queueWithDeadLetter(ORDERS_IMPORTED_QUEUE, ORDER_IMPORTED_KEY, dropflowExchange, deadLetterExchange));
        all.addAll(queueWithDeadLetter(SHIPMENT_DELIVERED_QUEUE, SHIPMENT_DELIVERED_KEY, dropflowExchange, deadLetterExchange));
        all.addAll(queueWithDeadLetter(SHIPMENT_FAILED_QUEUE, SHIPMENT_FAILED_KEY, dropflowExchange, deadLetterExchange));
        all.addAll(queueWithDeadLetter(m1Cancelled, ORDER_CANCELLED_KEY, dropflowExchange, deadLetterExchange));
        all.addAll(queueWithDeadLetter(m4Confirmed, ORDER_CONFIRMED_KEY, dropflowExchange, deadLetterExchange));
        all.addAll(queueWithDeadLetter(m7Confirmed, ORDER_CONFIRMED_KEY, dropflowExchange, deadLetterExchange));
        all.addAll(queueWithDeadLetter(m7Cancelled, ORDER_CANCELLED_KEY, dropflowExchange, deadLetterExchange));
        return new Declarables(all);
    }

    // Une file durable + sa DLQ, liees comme le font M1 et M2
    private static List<Declarable> queueWithDeadLetter(String queueName, String routingKey,
                                                        TopicExchange events, DirectExchange deadLetter) {
        String dlqName = queueName + ".dlq";
        Queue queue = QueueBuilder.durable(queueName)
                .deadLetterExchange(deadLetter.getName())
                .deadLetterRoutingKey(dlqName)
                .build();
        Queue dlq = QueueBuilder.durable(dlqName).build();
        return List.of(queue, dlq,
                BindingBuilder.bind(queue).to(events).with(routingKey),
                BindingBuilder.bind(dlq).to(deadLetter).with(dlqName));
    }

    // Un message invalide ne deviendra jamais valide : pas de nouvel essai, il part tout de suite dans la DLQ.
    // Les autres erreurs (ex : MySQL arrete) sont reessayees (max-attempts), puis le message part dans la DLQ.
    @Bean
    public RabbitRetryTemplateCustomizer noRetryForInvalidMessages(
            @Value("${spring.rabbitmq.listener.simple.retry.max-attempts:3}") int maxAttempts) {
        return (target, retryTemplate) -> {
            if (target == RabbitRetryTemplateCustomizer.Target.LISTENER) {
                retryTemplate.setRetryPolicy(new SimpleRetryPolicy(maxAttempts,
                        Map.of(AmqpRejectAndDontRequeueException.class, false,
                                MessageConversionException.class, false),
                        true, true));   // chercher aussi dans les causes ; reessayer par defaut
            }
        };
    }

    // Conversion automatique objet Java <-> JSON (Spring Boot l'applique a RabbitTemplate et aux listeners)
    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter(objectMapper);
        // Le type est deduit du parametre de la methode @RabbitListener, pas d'un en-tete
        // contenant un nom de classe Java (les autres services n'ont pas nos classes)
        DefaultJackson2JavaTypeMapper typeMapper = new DefaultJackson2JavaTypeMapper();
        typeMapper.setTypePrecedence(Jackson2JavaTypeMapper.TypePrecedence.INFERRED);
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }
}
