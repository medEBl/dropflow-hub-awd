package com.esprit.microservice.order.consumer;

import com.esprit.microservice.order.config.RabbitMQConfig;
import com.esprit.microservice.order.event.ParcelDeliveredEvent;
import com.esprit.microservice.order.event.ShipmentFailedEvent;
import com.esprit.microservice.order.exception.ConflictException;
import com.esprit.microservice.order.exception.ResourceNotFoundException;
import com.esprit.microservice.order.service.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

import java.util.function.BooleanSupplier;

// Ecoute M4 (logistique) : le colis est livre -> commande cloturee ; la livraison a echoue -> commande annulee.
// Meme principe que OrderImportedConsumer :
// - message traite, ou deja traite (doublon) : il quitte la file ;
// - message invalide, commande inconnue ou statut impossible : il part tout de suite dans la DLQ (visible, pas perdu) ;
// - autre erreur (ex : MySQL arrete) : Spring reessaie, puis DLQ.
@Service
public class ShipmentEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(ShipmentEventConsumer.class);

    private final OrderService orderService;

    public ShipmentEventConsumer(OrderService orderService) {
        this.orderService = orderService;
    }

    @RabbitListener(queues = RabbitMQConfig.SHIPMENT_DELIVERED_QUEUE)
    public void onParcelDelivered(ParcelDeliveredEvent event) {
        if (event == null || !ParcelDeliveredEvent.NAME.equals(event.event()) || event.orderId() == null) {
            throw reject("event " + ParcelDeliveredEvent.NAME + " et orderId requis", event);
        }
        handle(event, () -> orderService.closeDelivered(event.orderId()),
                "Commande " + event.orderId() + " cloturee : colis " + event.trackingNumber() + " livre");
    }

    @RabbitListener(queues = RabbitMQConfig.SHIPMENT_FAILED_QUEUE)
    public void onShipmentFailed(ShipmentFailedEvent event) {
        if (event == null || !ShipmentFailedEvent.NAME.equals(event.event())
                || !ShipmentFailedEvent.FAILED.equals(event.status()) || event.orderId() == null) {
            throw reject("event " + ShipmentFailedEvent.NAME + ", status FAILED et orderId requis", event);
        }
        handle(event, () -> orderService.cancelAfterFailedDelivery(event.orderId(), event.reason()),
                "Commande " + event.orderId() + " annulee : echec de livraison du colis " + event.trackingNumber());
    }

    // action : true si la commande a change, false s'il n'y avait rien a faire
    private void handle(Object event, BooleanSupplier action, String done) {
        try {
            if (action.getAsBoolean()) {
                log.info(done);
            } else {
                log.info("Message de M4 ignore, rien a changer : {}", event);
            }
        } catch (ConflictException | ResourceNotFoundException e) {
            throw reject(e.getMessage(), event);   // reessayer ne changerait rien
        }
    }

    private AmqpRejectAndDontRequeueException reject(String problem, Object event) {
        log.warn("Message de M4 refuse, envoye dans la DLQ : {} ({})", problem, event);
        return new AmqpRejectAndDontRequeueException("Message de M4 refuse : " + problem);
    }
}
