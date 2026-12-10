package com.dropwear.m1.messaging.event;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;

/**
 * M3 -&gt; M1 : ORDER_CANCELLED (clé de routage « orders.cancelled »). Cité par le README ; sa charge utile n'est pas
 * définie dans la présentation : M1 en fixe donc le contrat minimal, en lecteur tolérant (champs inconnus ignorés).
 *
 * <ul>
 *   <li>{@code orderId} (obligatoire) : toute déduction déjà appliquée à cette commande est réintégrée ;</li>
 *   <li>{@code reservationId} (optionnel) : la part restante de cette réservation est libérée.</li>
 * </ul>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderCancelledEvent(
        @NotBlank String eventId,
        @NotBlank String event,
        @NotBlank String source,
        @NotBlank String orderId,
        String merchantId,
        String productId,
        String variantSku,
        String reservationId,
        String reason,
        Instant timestamp,
        String correlationId) implements InboundEvent {

    public static final String NAME = "ORDER_CANCELLED";
}
