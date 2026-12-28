package tn.esprit.autoloc.transactionservice.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** Sent by M4 when a parcel is delivered and its cash collected. */
public record ParcelDeliveredEvent(String event, Long orderId, String trackingNumber, BigDecimal codCollected,
                                   Instant deliveredAt) {
}
