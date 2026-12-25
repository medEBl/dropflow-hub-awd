package tn.esprit.autoloc.transactionservice.dto;

import java.math.BigDecimal;

public class SettlementResponse {

    private Long orderId;

    private BigDecimal sellingPrice;
    private BigDecimal supplierPrice;
    private BigDecimal margin;

    private BigDecimal commissionRate;
    private BigDecimal platformCommission;

    private BigDecimal supplierEarning;
    private BigDecimal merchantEarning;

    private String status;

    public SettlementResponse() {
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public BigDecimal getSellingPrice() {
        return sellingPrice;
    }

    public void setSellingPrice(BigDecimal sellingPrice) {
        this.sellingPrice = sellingPrice;
    }

    public BigDecimal getSupplierPrice() {
        return supplierPrice;
    }

    public void setSupplierPrice(BigDecimal supplierPrice) {
        this.supplierPrice = supplierPrice;
    }

    public BigDecimal getMargin() {
        return margin;
    }

    public void setMargin(BigDecimal margin) {
        this.margin = margin;
    }

    public BigDecimal getCommissionRate() {
        return commissionRate;
    }

    public void setCommissionRate(BigDecimal commissionRate) {
        this.commissionRate = commissionRate;
    }

    public BigDecimal getPlatformCommission() {
        return platformCommission;
    }

    public void setPlatformCommission(BigDecimal platformCommission) {
        this.platformCommission = platformCommission;
    }

    public BigDecimal getSupplierEarning() {
        return supplierEarning;
    }

    public void setSupplierEarning(BigDecimal supplierEarning) {
        this.supplierEarning = supplierEarning;
    }

    public BigDecimal getMerchantEarning() {
        return merchantEarning;
    }

    public void setMerchantEarning(BigDecimal merchantEarning) {
        this.merchantEarning = merchantEarning;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
