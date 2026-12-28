package tn.esprit.autoloc.transactionservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

@Schema(description = "Total des commissions calculé par le service financier.")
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
