package com.dropflow.logistics.service;

import com.dropflow.logistics.dto.CarrierRequest;
import com.dropflow.logistics.dto.CarrierResponse;
import com.dropflow.logistics.entity.Carrier;
import com.dropflow.logistics.enums.CarrierType;
import com.dropflow.logistics.exception.ConflictException;
import com.dropflow.logistics.exception.ResourceNotFoundException;
import com.dropflow.logistics.repository.CarrierRepository;
import com.dropflow.logistics.repository.ShipmentRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Gestion des transporteurs : créer, lire, modifier, supprimer. */
@Service
@Transactional
public class CarrierService {

    private final CarrierRepository carriers;
    private final ShipmentRepository shipments;

    public CarrierService(CarrierRepository carriers, ShipmentRepository shipments) {
        this.carriers = carriers;
        this.shipments = shipments;
    }

    @Transactional(readOnly = true)
    public List<CarrierResponse> findAll() {
        return carriers.findAll(Sort.by("name")).stream().map(LogisticsMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public CarrierResponse findById(Long id) {
        return LogisticsMapper.toResponse(get(id));
    }

    public CarrierResponse create(CarrierRequest request) {
        String name = request.name().trim();
        requireFreeName(name, null);
        return LogisticsMapper.toResponse(carriers.saveAndFlush(new Carrier(name, typeOf(request))));
    }

    public CarrierResponse update(Long id, CarrierRequest request) {
        Carrier carrier = get(id);
        String name = request.name().trim();
        requireFreeName(name, id);
        carrier.update(name, typeOf(request));
        return LogisticsMapper.toResponse(carriers.saveAndFlush(carrier));
    }

    /** Un transporteur déjà choisi pour un colis reste : il fait partie de l'historique. */
    public void delete(Long id) {
        Carrier carrier = get(id);
        if (shipments.existsByCarrier_Id(id)) {
            throw new ConflictException("Carrier " + id + " is used by at least one parcel and cannot be deleted");
        }
        carriers.delete(carrier);
    }

    private Carrier get(Long id) {
        return carriers.findById(id).orElseThrow(() -> new ResourceNotFoundException("Carrier", id));
    }

    private void requireFreeName(String name, Long ownId) {
        carriers.findByNameIgnoreCase(name).filter(other -> !other.getId().equals(ownId)).ifPresent(other -> {
            throw new ConflictException("Carrier name already used: " + other.getName());
        });
    }

    private static CarrierType typeOf(CarrierRequest request) {
        return request.apiType() != null ? request.apiType() : CarrierType.MANUAL;
    }
}
