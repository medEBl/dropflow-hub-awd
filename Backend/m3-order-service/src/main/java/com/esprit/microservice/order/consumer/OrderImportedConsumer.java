package com.esprit.microservice.order.consumer;

import com.esprit.microservice.order.config.RabbitMQConfig;
import com.esprit.microservice.order.event.ExternalOrderImportedEvent;
import com.esprit.microservice.order.exception.ConflictException;
import com.esprit.microservice.order.service.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

// Ecoute la queue ou M2 publie les commandes importees (Shopify, etc.)
@Service
public class OrderImportedConsumer {

    private static final Logger log = LoggerFactory.getLogger(OrderImportedConsumer.class);

    private final OrderService orderService;

    public OrderImportedConsumer(OrderService orderService) {
        this.orderService = orderService;
    }

    // Le message JSON est converti automatiquement en ExternalOrderImportedEvent.
    // Si la methode se termine sans exception, Spring ACQUITTE le message (il quitte la queue).
    @RabbitListener(queues = RabbitMQConfig.ORDERS_IMPORTED_QUEUE)
    public void onOrderImported(ExternalOrderImportedEvent event) {
        if (isInvalid(event)) {
            // Message inexploitable : on l'ecarte (le relire donnerait toujours la meme erreur)
            log.warn("Import ignore, message invalide (merchantId, productId, variantSku, clientName, clientPhone, codAmount >= 0 requis) : {}", event);
            return;
        }
        try {
            var order = orderService.createFromImport(event);
            log.info("Commande {} creee depuis l'import {} (statut {})",
                    order.id(), event.externalId(), order.status());
        } catch (ConflictException e) {
            // Idempotence : M2 peut renvoyer deux fois la meme commande, on ne cree pas de doublon
            log.warn("Import ignore (doublon) : {}", e.getMessage());
        }
        // Toute autre exception (ex : MySQL arrete) remonte : Spring retente (voir application.properties)
    }

    private boolean isInvalid(ExternalOrderImportedEvent e) {
        return e == null
                || isBlank(e.merchantId()) || isBlank(e.productId()) || isBlank(e.variantSku())
                || isBlank(e.clientName()) || isBlank(e.clientPhone())
                // codAmount (montant a encaisser) donne le prix : sans lui, la commande ne peut pas etre calculee
                || e.codAmount() == null || e.codAmount().signum() < 0;
    }

    private boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
