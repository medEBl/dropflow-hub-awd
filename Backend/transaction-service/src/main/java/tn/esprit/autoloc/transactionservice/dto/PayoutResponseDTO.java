package tn.esprit.autoloc.transactionservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import tn.esprit.autoloc.transactionservice.enums.PayoutStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Schema(description = "Demande de payout et état courant.")
public class PayoutResponseDTO {

    private Long id;
    private String merchantId;
    private BigDecimal amount;
    private PayoutStatus status;
    private String idempotencyKey;
    private String paymentMethod;
    private String paymentDetails;
    private String note;
    private LocalDateTime requestedAt;
    private LocalDateTime processedAt;

    public PayoutResponseDTO() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getMerchantId() { return merchantId; }
    public void setMerchantId(String merchantId) { this.merchantId = merchantId; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public PayoutStatus getStatus() { return status; }
    public void setStatus(PayoutStatus status) { this.status = status; }
    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }
    public String getPaymentDetails() { return paymentDetails; }
    public void setPaymentDetails(String paymentDetails) { this.paymentDetails = paymentDetails; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public LocalDateTime getRequestedAt() { return requestedAt; }
    public void setRequestedAt(LocalDateTime requestedAt) { this.requestedAt = requestedAt; }
    public LocalDateTime getProcessedAt() { return processedAt; }
    public void setProcessedAt(LocalDateTime processedAt) { this.processedAt = processedAt; }
}
