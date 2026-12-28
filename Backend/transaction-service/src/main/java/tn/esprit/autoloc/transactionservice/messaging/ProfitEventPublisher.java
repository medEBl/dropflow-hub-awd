package tn.esprit.autoloc.transactionservice.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tn.esprit.autoloc.transactionservice.config.RabbitMQConfig;
import tn.esprit.autoloc.transactionservice.dto.ProfitCreditedEvent;

/** Publishes after the commit: a rolled-back settlement never sends an event. The wallet does not depend on RabbitMQ. */
@Component
public class ProfitEventPublisher {

    private static final Logger logger = LoggerFactory.getLogger(ProfitEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;

    public ProfitEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(ProfitCreditedEvent event) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.EVENTS_EXCHANGE, RabbitMQConfig.PROFIT_CREDITED_KEY, event);
        } catch (AmqpException exception) {
            logger.error("RabbitMQ unavailable, event NOT published: {}", event, exception);
        }
    }
}
