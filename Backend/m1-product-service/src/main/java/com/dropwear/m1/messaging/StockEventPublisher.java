package com.dropwear.m1.messaging;

import com.dropwear.m1.messaging.event.StockLowAlertEvent;

/** Port de publication des événements émis par M1 (implémentation : RabbitMQ). */
public interface StockEventPublisher {

    /**
     * Publie STOCK_LOW_ALERT vers M7.
     *
     * @throws EventPublishException si le broker n'a pas confirmé la publication (l'appelant doit alors réarmer l'alerte)
     */
    void publishStockLowAlert(StockLowAlertEvent event);
}
