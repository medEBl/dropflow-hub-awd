package tn.esprit.autoloc.transactionservice.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public class RefundRequestDTO {

    @NotNull
    @Positive
    private Long orderId;

    @Size(max = 255)
    private String description;

    public RefundRequestDTO() {
    }

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
