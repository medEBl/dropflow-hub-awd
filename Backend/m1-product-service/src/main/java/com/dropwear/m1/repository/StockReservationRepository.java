package com.dropwear.m1.repository;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import com.dropwear.m1.domain.ReservationStatus;
import com.dropwear.m1.domain.StockReservation;

public interface StockReservationRepository extends MongoRepository<StockReservation, String> {

    /** Réservations ACTIVE d'un marchand sur un SKU, la plus proche de l'expiration d'abord (consommées en premier). */
    List<StockReservation> findByMerchantIdAndProductIdAndVariantSkuAndStatusOrderByExpiresAtAsc(
            String merchantId, String productId, String variantSku, ReservationStatus status);

    List<StockReservation> findByProductIdAndStatus(String productId, ReservationStatus status, Pageable pageable);
}
