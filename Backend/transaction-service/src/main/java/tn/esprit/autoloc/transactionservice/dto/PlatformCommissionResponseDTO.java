package tn.esprit.autoloc.transactionservice.dto;

import java.math.BigDecimal;

public class PlatformCommissionResponseDTO {

    private BigDecimal totalCommissions;

    public PlatformCommissionResponseDTO() {
    }

    public PlatformCommissionResponseDTO(BigDecimal totalCommissions) {
        this.totalCommissions = totalCommissions;
    }

    public BigDecimal getTotalCommissions() { return totalCommissions; }
    public void setTotalCommissions(BigDecimal totalCommissions) { this.totalCommissions = totalCommissions; }
}
