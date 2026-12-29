package com.dropflow.logistics.service;

import com.dropflow.logistics.dto.CarrierResponse;
import com.dropflow.logistics.dto.ItemResponse;
import com.dropflow.logistics.dto.PackResponse;
import com.dropflow.logistics.dto.PickupResponse;
import com.dropflow.logistics.dto.ShipmentResponse;
import com.dropflow.logistics.entity.Carrier;
import com.dropflow.logistics.entity.PickupRequest;
import com.dropflow.logistics.entity.Shipment;

import java.util.List;

/** Conversion entités -> DTO : les entités JPA ne sortent jamais du microservice. */
public final class LogisticsMapper {

    private LogisticsMapper() {
    }

    public static PickupResponse toResponse(PickupRequest pickup) {
        Shipment s = pickup.getShipment();
        return new PickupResponse(pickup.getId(), s.getId(), s.getOrderId(), pickup.getSupplierId(),
                s.getProductId(), items(s), pickup.getStatus(), pickup.getScheduledAt(), pickup.getCollectedAt(),
                pickup.getCollectedBy(), pickup.getNotes());
    }

    public static ShipmentResponse toResponse(Shipment s) {
        return new ShipmentResponse(s.getId(), s.getOrderId(), s.getExchangeId(), s.getType(),
                s.getMerchantId(), s.getProductId(), s.getSku(), s.getQuantity(), items(s), s.getStatus(), s.getTrackingNumber(),
                s.getCarrier() != null ? s.getCarrier().getName() : null,
                s.getPackage() != null ? s.getPackage().getWeightGrams() : null,
                s.getCodAmount(), s.getCodCollected(), s.getFailureReason(),
                s.getCreatedAt(), s.getPackedAt(), s.getShippedAt(), s.getDeliveredAt());
    }

    private static List<ItemResponse> items(Shipment s) {
        return s.getItems().stream().map(i -> new ItemResponse(i.getProductId(), i.getSku(), i.getQuantity())).toList();
    }

    public static CarrierResponse toResponse(Carrier c) {
        return new CarrierResponse(c.getId(), c.getName(), c.getApiType());
    }

    public static PackResponse toPackResponse(Shipment s) {
        return new PackResponse(s.getId(), s.getTrackingNumber(), s.getStatus(), s.getCarrier().getName(),
                s.getPackage().getLabelUrl());
    }
}
