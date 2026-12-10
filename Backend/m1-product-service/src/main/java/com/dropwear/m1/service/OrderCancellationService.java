package com.dropwear.m1.service;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.dropwear.m1.domain.StockReservation;
import com.dropwear.m1.exception.ConflictException;
import com.dropwear.m1.messaging.event.OrderCancelledEvent;
import com.dropwear.m1.security.Actor;

/**
 * Réaction à ORDER_CANCELLED (M3) : compense les effets de la commande sur le stock.
 *
 * <ul>
 *   <li>toute déduction APPLIED de {@code orderId} est réintégrée au stock partagé ;</li>
 *   <li>si {@code reservationId} est fourni, la part non consommée de cette réservation est libérée.</li>
 * </ul>
 *
 * Idempotent par nature (transitions d'état atomiques) en plus de l'idempotence par eventId du consommateur.
 * Une commande sans effet de stock (jamais déduite, réservation inconnue) est un succès sans effet, pas une erreur.
 */
@Service
public class OrderCancellationService {

    private static final Logger log = LoggerFactory.getLogger(OrderCancellationService.class);

    private final DeductionService deductionService;
    private final ReservationService reservationService;

    public OrderCancellationService(DeductionService deductionService, ReservationService reservationService) {
        this.deductionService = deductionService;
        this.reservationService = reservationService;
    }

    public void handle(OrderCancelledEvent event) {
        Actor system = Actor.system();
        String orderId = event.orderId().trim();
        int reversed = deductionService.reverseOrder(orderId, system);

        boolean reservationFound = false;
        if (event.reservationId() != null && !event.reservationId().isBlank()) {
            try {
                Optional<StockReservation> reservation = reservationService.cancelBySystem(event.reservationId().trim());
                reservationFound = reservation.isPresent();
                if (!reservationFound) {
                    log.warn("event=order_cancelled_unknown_reservation orderId={} reservationId={}", orderId, event.reservationId());
                }
            } catch (ConflictException consumed) {
                // réservation entièrement consommée : rien à libérer (la réintégration passe par la déduction)
                log.info("event=order_cancelled_reservation_not_releasable reservationId={} reason={}",
                        event.reservationId(), consumed.getCode());
            }
        }
        log.info("event=order_cancelled_handled orderId={} deductionsReversed={} reservationFound={}", orderId, reversed, reservationFound);
    }
}
