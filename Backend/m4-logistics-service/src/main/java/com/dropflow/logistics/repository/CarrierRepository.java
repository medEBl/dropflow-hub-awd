package com.dropflow.logistics.repository;

import com.dropflow.logistics.entity.Carrier;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CarrierRepository extends JpaRepository<Carrier, Long> {

    Optional<Carrier> findByNameIgnoreCase(String name);
}
