package tn.esprit.autoloc.transactionservice.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration
public class RabbitMQConfig {

    /** The team's shared exchange. */
    public static final String EVENTS_EXCHANGE = "dropflow.events.topic";
    /** Still used by M4's branch. Bound too, so M5 works before and after M4 moves to the shared one. */
    public static final String M4_EXCHANGE = "dropflow.events";
    public static final String DEAD_LETTER_EXCHANGE = "dropflow.events.dlx";

    public static final String PARCELS_QUEUE = "dropflow.parcels.delivered";
    public static final String PARCELS_RETRY_QUEUE = PARCELS_QUEUE + ".retry";
    public static final String PARCELS_DEAD_LETTER_QUEUE = PARCELS_QUEUE + ".dlq";
    public static final String PARCEL_DELIVERED_KEY = "shipment.delivered";
    public static final int RETRY_DELAY_MS = 30_000;

    /** M7 listens to transactions.# */
    public static final String PROFIT_CREDITED_KEY = "transactions.profit.credited";

    @Bean
    public Declarables rabbitTopology() {
        TopicExchange events = new TopicExchange(EVENTS_EXCHANGE, true, false);
        TopicExchange m4Events = new TopicExchange(M4_EXCHANGE, true, false);
        DirectExchange deadLetters = new DirectExchange(DEAD_LETTER_EXCHANGE, true, false);

        Queue parcels = QueueBuilder.durable(PARCELS_QUEUE)
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(PARCELS_DEAD_LETTER_QUEUE)
                .build();
        // No consumer: a message expires after the delay and goes back to the main queue (default exchange)
        Queue retry = QueueBuilder.durable(PARCELS_RETRY_QUEUE)
                .ttl(RETRY_DELAY_MS)
                .deadLetterExchange("")
                .deadLetterRoutingKey(PARCELS_QUEUE)
                .build();
        Queue deadLetterQueue = QueueBuilder.durable(PARCELS_DEAD_LETTER_QUEUE).build();

        Binding fromTeam = BindingBuilder.bind(parcels).to(events).with(PARCEL_DELIVERED_KEY);
        Binding fromM4 = BindingBuilder.bind(parcels).to(m4Events).with(PARCEL_DELIVERED_KEY);
        Binding toDeadLetters = BindingBuilder.bind(deadLetterQueue).to(deadLetters).with(PARCELS_DEAD_LETTER_QUEUE);
        return new Declarables(events, m4Events, deadLetters, parcels, retry, deadLetterQueue,
                fromTeam, fromM4, toDeadLetters);
    }

    @Bean
    public MessageConverter rabbitMessageConverter(JsonMapper jsonMapper) {
        return new JacksonJsonMessageConverter(jsonMapper, "tn.esprit.autoloc.transactionservice.dto");
    }
}
