package tn.esprit.autoloc.transactionservice.dto;

import java.time.LocalDateTime;
import io.swagger.v3.oas.annotations.media.Schema;
import tn.esprit.autoloc.transactionservice.enums.SettlementStatus;

import java.math.BigDecimal;

@Schema(description = "Résultat calculé par M5 pour un settlement traité.")
public class SettlementResponseDTO {

    private Long settlementId;
    private Long orderId;
    private String merchantId;
    @Schema(description = "Absent quand la commande mélange plusieurs fournisseurs")
    private String supplierId;
    private LocalDateTime deliveredAt;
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

    public Long getSettlementId() { return settlementId; }
    public void setSettlementId(Long settlementId) { this.settlementId = settlementId; }
    public String getMerchantId() { return merchantId; }
    public void setMerchantId(String merchantId) { this.merchantId = merchantId; }
    public String getSupplierId() { return supplierId; }
    public void setSupplierId(String supplierId) { this.supplierId = supplierId; }
    public LocalDateTime getDeliveredAt() { return deliveredAt; }
    public void setDeliveredAt(LocalDateTime deliveredAt) { this.deliveredAt = deliveredAt; }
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
