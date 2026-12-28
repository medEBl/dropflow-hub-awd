package tn.esprit.autoloc.transactionservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import tn.esprit.autoloc.transactionservice.enums.SettlementStatus;

import java.math.BigDecimal;

@Schema(description = "Résultat calculé par M5 pour un settlement traité.")
public class SettlementResponseDTO {

    private Long orderId;
    private BigDecimal supplierPrice;
    private BigDecimal sellingPrice;
    private BigDecimal margin;
    private BigDecimal commissionRate;
    private BigDecimal platformCommission;
    private BigDecimal supplierEarning;
    private BigDecimal merchantEarning;
    private SettlementStatus status;

    public SettlementResponseDTO() {
    }

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public BigDecimal getSupplierPrice() { return supplierPrice; }
    public void setSupplierPrice(BigDecimal supplierPrice) { this.supplierPrice = supplierPrice; }
    public BigDecimal getSellingPrice() { return sellingPrice; }
    public void setSellingPrice(BigDecimal sellingPrice) { this.sellingPrice = sellingPrice; }
    public BigDecimal getMargin() { return margin; }
    public void setMargin(BigDecimal margin) { this.margin = margin; }
    public BigDecimal getCommissionRate() { return commissionRate; }
    public void setCommissionRate(BigDecimal commissionRate) { this.commissionRate = commissionRate; }
    public BigDecimal getPlatformCommission() { return platformCommission; }
    public void setPlatformCommission(BigDecimal platformCommission) { this.platformCommission = platformCommission; }
    public BigDecimal getSupplierEarning() { return supplierEarning; }
    public void setSupplierEarning(BigDecimal supplierEarning) { this.supplierEarning = supplierEarning; }
    public BigDecimal getMerchantEarning() { return merchantEarning; }
    public void setMerchantEarning(BigDecimal merchantEarning) { this.merchantEarning = merchantEarning; }
    public SettlementStatus getStatus() { return status; }
    public void setStatus(SettlementStatus status) { this.status = status; }
}
