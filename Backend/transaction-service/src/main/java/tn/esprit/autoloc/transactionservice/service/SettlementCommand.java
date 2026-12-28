package tn.esprit.autoloc.transactionservice.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** A delivered order ready to be split. An order may contain products of several suppliers. */
public record SettlementCommand(Long orderId, String merchantId, List<SupplierShare> suppliers,
                                BigDecimal codCollected, LocalDateTime deliveredAt) {

    public record SupplierShare(String supplierId, BigDecimal amount) {
    }
}
