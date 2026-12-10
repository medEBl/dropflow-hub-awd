package com.dropflow.logistics.enums;

/**
 * Cycle de vie physique d'un colis (Shipment).
 * TO_COLLECT -> COLLECTED -> PACKED -> IN_TRANSIT -> DELIVERED
 *                 \-> ANOMALY (produit indisponible)      \-> FAILED (livraison échouée)
 */
public enum ShipmentStatus {
    TO_COLLECT,
    COLLECTED,
    PACKED,
    IN_TRANSIT,
    DELIVERED,
    FAILED,
    ANOMALY
}
