package tn.esprit.autoloc.transactionservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(description = "Totaux des commandes réglées sur la période (jours inclus), hors commandes remboursées.")
public record FinancialReportDTO(LocalDate from, LocalDate to, long settledOrders, BigDecimal totalSales,
                                 BigDecimal totalSupplierShare, BigDecimal totalCommission, BigDecimal netProfit) {
}
