package tn.esprit.autoloc.transactionservice.repository;

import tn.esprit.autoloc.transactionservice.dto.FinancialReportDTO;

import java.math.BigDecimal;
import java.time.LocalDate;

public record SettlementTotals(long orders, BigDecimal sales, BigDecimal supplierShare, BigDecimal commission,
                               BigDecimal netProfit) {

    public FinancialReportDTO toReport(LocalDate from, LocalDate to) {
        return new FinancialReportDTO(from, to, orders, sales, supplierShare, commission, netProfit);
    }
}
