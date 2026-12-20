package com.esprit.microservice.order.consumer;

import com.esprit.microservice.order.config.RabbitMQConfig;
import com.esprit.microservice.order.event.ExternalOrderImportedEvent;
import com.esprit.microservice.order.exception.ConflictException;
import com.esprit.microservice.order.service.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

// Ecoute la file ou M2 publie les commandes importees (Shopify, WooCommerce...)
@Service
public class OrderImportedConsumer {

    private static final Logger log = LoggerFactory.getLogger(OrderImportedConsumer.class);

    private final OrderService orderService;

    public OrderImportedConsumer(OrderService orderService) {
        this.orderService = orderService;
    }

    // Le message JSON est converti automatiquement en ExternalOrderImportedEvent.
    // - methode terminee sans exception : Spring ACQUITTE le message (il quitte la file) ;
    // - message invalide : rejete tout de suite, il part dans la DLQ m3.orders.imported.dlq (visible, pas perdu) ;
    // - autre erreur (ex : MySQL arrete) : Spring reessaie (application.properties), puis DLQ.
    @RabbitListener(queues = RabbitMQConfig.ORDERS_IMPORTED_QUEUE)
    public void onOrderImported(ExternalOrderImportedEvent event) {
        String problem = validate(event);
        if (problem != null) {
            log.warn("Import refuse, envoye dans la DLQ : {} ({})", problem, event);
            throw new AmqpRejectAndDontRequeueException("Message EXTERNAL_ORDER_IMPORTED invalide : " + problem);
        }
        try {
            var order = orderService.createFromImport(event);
            log.info("Commande {} creee depuis l'import {} {} ({} ligne(s), statut {})",
                    order.id(), event.platform(), event.externalOrderId(), event.lines().size(), order.status());
        } catch (ConflictException e) {
            // Idempotence : la meme commande (plateforme + id externe) ne cree jamais de doublon
            log.warn("Import ignore (doublon) : {}", e.getMessage());
        }
    }

    // null si le message est exploitable, sinon la raison du refus
    private String validate(ExternalOrderImportedEvent e) {
        if (e == null) return "corps vide";
        if (!ExternalOrderImportedEvent.NAME.equals(e.event())) return "event doit etre " + ExternalOrderImportedEvent.NAME;
        if (isBlank(e.platform()) || isBlank(e.externalOrderId())) return "platform et externalOrderId requis";
        if (isBlank(e.merchant())) return "merchantId ou shopId requis";
        if (isBlank(e.customerName()) || isBlank(e.customerPhone())) return "customerName et customerPhone requis";
        if (e.totalAmount() != null && e.totalAmount().signum() < 0) return "totalAmount doit etre >= 0";
        if (e.lines() == null || e.lines().isEmpty()) return "au moins une ligne requise";
        for (ExternalOrderImportedEvent.Line line : e.lines()) {
            if (line == null || isBlank(line.productId()) || isBlank(line.sku())) return "chaque ligne a besoin de productId et sku";
            if (line.quantity() == null || line.quantity() < 1) return "quantity >= 1 requis pour " + line.sku();
            if (line.unitPrice() == null || line.unitPrice().signum() < 0) return "unitPrice >= 0 requis pour " + line.sku();
        }
        return null;
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
