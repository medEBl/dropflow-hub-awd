package com.dropwear.m1.service;

import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.dropwear.m1.domain.MovementType;
import com.dropwear.m1.domain.StockMovement;
import com.dropwear.m1.repository.StockMovementRepository;
import com.dropwear.m1.security.Actor;

/** Enregistre le journal des mouvements de stock (append-only). */
@Component
public class MovementRecorder {

    private static final Logger log = LoggerFactory.getLogger(MovementRecorder.class);

    private final StockMovementRepository repository;

    public MovementRecorder(StockMovementRepository repository) {
        this.repository = repository;
    }

    public void record(String productId, String sku, MovementType type, int quantity, String reservationId,
                       String referenceId, String merchantId, Actor actor) {
        StockMovement movement = new StockMovement();
        movement.setId("mov_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
        movement.setProductId(productId);
        movement.setVariantSku(sku);
        movement.setType(type);
        movement.setQuantity(quantity);
        movement.setReservationId(reservationId);
        movement.setReferenceId(referenceId);
        movement.setMerchantId(merchantId);
        movement.setActor(actor != null ? actor.subject() : Actor.SYSTEM_SUBJECT);
        movement.setCreatedAt(Instant.now());
        try {
            repository.insert(movement);
        } catch (RuntimeException e) {
            // Le compteur de stock est déjà modifié : on ne peut pas annuler. La trace est conservée dans les logs.
            log.error("event=movement_record_failed productId={} sku={} type={} qty={} reservationId={} referenceId={} reason={}",
                    productId, sku, type, quantity, reservationId, referenceId, e.toString());
        }
    }
}
