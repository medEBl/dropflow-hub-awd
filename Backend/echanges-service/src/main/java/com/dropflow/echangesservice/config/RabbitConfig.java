package com.dropflow.echangesservice.config;

import com.dropflow.echangesservice.event.ExchangeApprovedEvent;
import com.dropflow.echangesservice.event.ExchangeEvents;
import com.dropflow.echangesservice.event.ExchangeLoggedEvent;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

/**
 * S7: M6 only publishes. It declares the team's topic exchange with the same settings as M1, M2 and M3 (RabbitMQ keeps the existing one);
 * each consumer (M4, M1, M7) declares and binds its own queue.
 */
@Configuration
public class RabbitConfig {

    @Bean
    public TopicExchange exchangesTopic() {
        return new TopicExchange(ExchangeEvents.EXCHANGE, true, false);
    }

    /**
     * JSON bodies, dates as ISO-8601 strings. The __TypeId__ header carries "EXCHANGE_APPROVED" / "EXCHANGE_LOGGED"
     * instead of M6's Java class name, so consumers map it to their own classes.
     */
    @Bean
    public MessageConverter rabbitMessageConverter(JsonMapper jsonMapper) {
        DefaultJacksonJavaTypeMapper typeMapper = new DefaultJacksonJavaTypeMapper();
        typeMapper.setIdClassMapping(Map.of(
                ExchangeEvents.APPROVED_TYPE, ExchangeApprovedEvent.class,
                ExchangeEvents.LOGGED_TYPE, ExchangeLoggedEvent.class));
        JacksonJsonMessageConverter converter = new JacksonJsonMessageConverter(jsonMapper);
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }
}
