package tn.esprit.autoloc.transactionservice.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tn.esprit.autoloc.transactionservice.enums.PayoutStatus;

public class PayoutStatusUpdateDTO {

    @NotNull
    private PayoutStatus status;

    @Size(max = 500)
    private String adminNote;

    public PayoutStatusUpdateDTO() {
    }

    public PayoutStatus getStatus() {
        return status;
    }

    public void setStatus(PayoutStatus status) {
        this.status = status;
    }

    public String getAdminNote() {
        return adminNote;
    }

    public void setAdminNote(String adminNote) {
        this.adminNote = adminNote;
    }
}
