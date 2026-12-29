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

    /** Un transporteur utilisé par un colis ne peut pas être supprimé. */
    boolean existsByCarrier_Id(Long carrierId);

    /** Filtres optionnels par statut et par marchand (null = tous) ; transporteur, emballage et articles chargés d'un coup (évite le N+1). */
    @Query("""
            select s from Shipment s left join fetch s.carrier left join fetch s.packageInfo
                left join fetch s.items
            where (:status is null or s.status = :status)
              and (:merchantId is null or s.merchantId = :merchantId)
            order by s.createdAt desc, s.id desc
            """)
    List<Shipment> search(@Param("status") ShipmentStatus status, @Param("merchantId") String merchantId);
}
