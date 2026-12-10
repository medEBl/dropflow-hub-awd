package com.dropwear.m1.messaging;

import java.time.Duration;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Noms de l'échange, des clés de routage et des files RabbitMQ : source unique de vérité (préfixe
 * {@code dropflow.messaging}), jamais codés en dur ailleurs dans l'application.
 */
@Component
@ConfigurationProperties(prefix = "dropflow.messaging")
@Getter
@Setter
public class MessagingProperties {

    /** Échange topic durable commun à tous les microservices DropFlow. */
    private String exchange = "dropflow.events.topic";

    /** Échange des lettres mortes (direct, durable). */
    private String deadLetterExchange = "dropflow.events.dlx";

    /**
     * Déclare aussi la file d'audit de M7 (idempotent) pour qu'aucun STOCK_LOW_ALERT ne soit perdu tant que M7
     * n'est pas démarré. M7 doit déclarer la même file avec les mêmes arguments.
     */
    private boolean declareM7Queue = true;

    /** Attente maximale de l'accusé de réception (publisher confirm) du broker. */
    private Duration publishConfirmTimeout = Duration.ofSeconds(5);

    private int consumerPrefetch = 10;
    private int consumerConcurrency = 1;
    private int consumerMaxConcurrency = 3;

    private final RoutingKeys routingKeys = new RoutingKeys();
    private final Queues queues = new Queues();
    private final Retry retry = new Retry();

    public static String deadLetterQueueOf(String queue) {
        return queue + ".dlq";
    }

    @Getter
    @Setter
    public static class RoutingKeys {
        /** Publié par M1, consommé par M7. */
        private String stockLowAlert = "stock.low";
        /** Publié par M3, consommé par M1 (libération des réservations / réintégration du stock). */
        private String orderCancelled = "orders.cancelled";
    }

    @Getter
    @Setter
    public static class Queues {
        /** File durable de M1 pour ORDER_CANCELLED. */
        private String orderCancelled = "m1.orders.cancelled";
        /** File durable de M7 pour STOCK_LOW_ALERT. */
        private String m7StockLowAlert = "m7.stock.low";
    }

    @Getter
    @Setter
    public static class Retry {
        /** Nombre total de tentatives (1 = pas de nouvelle tentative). */
        private int maxAttempts = 4;
        private Duration initialInterval = Duration.ofMillis(500);
        private double multiplier = 2.0;
        private Duration maxInterval = Duration.ofSeconds(10);
    }
}
