package com.dropflow.logistics.repository;

import com.dropflow.logistics.entity.PickupRequest;
import com.dropflow.logistics.enums.PickupStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PickupRequestRepository extends JpaRepository<PickupRequest, Long> {

    /** Collectes triées par date prévue (les plus anciennes d'abord), avec leur colis. */
    @Query("""
            select p from PickupRequest p join fetch p.shipment
            where (:status is null or p.status = :status)
            order by p.scheduledAt asc, p.id asc
            """)
    List<PickupRequest> search(@Param("status") PickupStatus status);
}
