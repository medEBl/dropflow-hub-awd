package com.dropflow.logistics.repository;

import com.dropflow.logistics.entity.Shipment;
import com.dropflow.logistics.enums.ShipmentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ShipmentRepository extends JpaRepository<Shipment, Long> {

    /** Idempotence des consommateurs RabbitMQ. */
    boolean existsBySourceEventKey(String sourceEventKey);

    boolean existsByTrackingNumber(String trackingNumber);

    /** Filtre optionnel par statut ; transporteur et colis chargés d'un coup (évite le N+1). */
    @Query("""
            select s from Shipment s left join fetch s.carrier left join fetch s.packageInfo
            where (:status is null or s.status = :status)
            order by s.createdAt desc, s.id desc
            """)
    List<Shipment> search(@Param("status") ShipmentStatus status);
}
