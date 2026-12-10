package com.dropwear.m1.scheduling;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.dropwear.m1.service.ReservationService;

/**
 * Tâche planifiée : libère les réservations ACTIVE dont {@code expiresAt} est dépassé (le stock retourne au stock
 * partagé) et termine les libérations interrompues. Sans risque de double libération : chaque réservation ne
 * peut être fermée qu'une fois (transition atomique), y compris avec plusieurs instances de M1.
 */
@Component
@ConditionalOnProperty(name = "dropflow.m1.reservation.expiry-enabled", havingValue = "true", matchIfMissing = true)
public class ReservationExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(ReservationExpiryJob.class);

    private final ReservationService reservationService;

    public ReservationExpiryJob(ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @Scheduled(fixedDelayString = "${dropflow.m1.reservation.expiry-scan-interval:PT30S}",
            initialDelayString = "${dropflow.m1.reservation.expiry-scan-interval:PT30S}")
    public void releaseExpiredReservations() {
        try {
            int released = reservationService.releaseExpired();
            if (released > 0) {
                log.info("event=reservations_expired count={}", released);
            }
        } catch (RuntimeException e) {
            // La tâche ne doit jamais s'arrêter : l'erreur est journalisée et le prochain passage réessaie.
            log.error("event=reservation_expiry_failed reason={}", e.toString(), e);
        }
    }
}
