package tn.esprit.autoloc.transactionservice.listener;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import tn.esprit.autoloc.transactionservice.config.RabbitMQConfig;
import tn.esprit.autoloc.transactionservice.dto.ParcelDeliveredEvent;
import tn.esprit.autoloc.transactionservice.exception.DependencyUnavailableException;
import tn.esprit.autoloc.transactionservice.exception.OrderAlreadySettledException;
import tn.esprit.autoloc.transactionservice.service.DeliveredOrderService;

import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * M4's PARCEL_DELIVERED triggers the settlement.
 * M1 or M3 down: the message waits in the retry queue and comes back, for as long as the price is not verified.
 * Invalid message or order: it leaves the listener as an exception and ends in the dead-letter queue.
 */
@Component
public class ParcelDeliveredListener {

    private static final Logger logger = LoggerFactory.getLogger(ParcelDeliveredListener.class);

    private final DeliveredOrderService deliveredOrderService;
    private final RabbitTemplate rabbitTemplate;

    public ParcelDeliveredListener(DeliveredOrderService deliveredOrderService, RabbitTemplate rabbitTemplate) {
        this.deliveredOrderService = deliveredOrderService;
        this.rabbitTemplate = rabbitTemplate;
    }

    @RabbitListener(queues = RabbitMQConfig.PARCELS_QUEUE)
    public void onParcelDelivered(ParcelDeliveredEvent event) {
        if (event == null || event.orderId() == null || event.codCollected() == null) {
            throw new IllegalArgumentException("PARCEL_DELIVERED needs orderId and codCollected");
        }
        LocalDateTime deliveredAt = event.deliveredAt() == null ? LocalDateTime.now()
                : LocalDateTime.ofInstant(event.deliveredAt(), ZoneId.systemDefault());
        try {
            deliveredOrderService.settle(event.orderId(), event.codCollected(), deliveredAt);
            logger.info("Order {} settled", event.orderId());
        } catch (OrderAlreadySettledException duplicate) {
            logger.info("Order {} already settled, event ignored", event.orderId());
        } catch (DependencyUnavailableException unavailable) {
            logger.warn("Order {} will be retried in {} ms: {}", event.orderId(), RabbitMQConfig.RETRY_DELAY_MS,
                    unavailable.getMessage());
            rabbitTemplate.convertAndSend("", RabbitMQConfig.PARCELS_RETRY_QUEUE, event);
        }
    }
}
