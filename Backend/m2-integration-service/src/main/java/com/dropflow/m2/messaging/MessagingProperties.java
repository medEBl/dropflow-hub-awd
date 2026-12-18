package com.dropflow.m2.messaging;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Noms RabbitMQ de M2, lus dans m2-integration-service.yml (dropflow.messaging.*) — comme M1, aucun nom en dur dans le code.
 *
 * @param declarePeerQueues déclare aussi les files de M3 et M7 (idempotent) pour ne perdre aucun événement tant
 *                          qu'ils ne sont pas démarrés ; ils doivent les déclarer avec les mêmes arguments.
 */
@ConfigurationProperties("dropflow.messaging")
public record MessagingProperties(
        @DefaultValue("dropflow.events.topic") String exchange,
        @DefaultValue("dropflow.events.dlx") String deadLetterExchange,
        @DefaultValue RoutingKeys routingKeys,
        @DefaultValue Queues queues,
        @DefaultValue("true") boolean declarePeerQueues,
        @DefaultValue("5s") Duration publishConfirmTimeout) {

    public record RoutingKeys(
            /* M2 → M2 (traitement asynchrone) et M7 (journal) */
            @DefaultValue("webhooks.received") String webhookReceived,
            /* M2 → M3 : EXTERNAL_ORDER_IMPORTED */
            @DefaultValue("orders.imported") String orderImported,
            /* M2 → M7 : WEBHOOK_SYNC_FAILED */
            @DefaultValue("webhooks.sync-failed") String syncFailed) {
    }

    public record Queues(
            @DefaultValue("m2.webhooks.received") String webhookReceived,
            @DefaultValue("m3.orders.imported") String m3OrderImported,
            @DefaultValue("m7.webhooks.sync-failed") String m7SyncFailed) {
    }

    public static String deadLetterQueueOf(String queue) {
        return queue + ".dlq";
    }
}
