package tn.esprit.autoloc.transactionservice.dto;

import java.math.BigDecimal;

public class WalletResponseDTO {

    private Long ownerId;
    private String walletType;
    private BigDecimal totalEarnings;
    private BigDecimal availableBalance;

    public WalletResponseDTO() {
    }

    public WalletResponseDTO(Long ownerId, String walletType, BigDecimal totalEarnings, BigDecimal availableBalance) {
        this.ownerId = ownerId;
        this.walletType = walletType;
        this.totalEarnings = totalEarnings;
        this.availableBalance = availableBalance;
    }

    public Long getOwnerId() { return ownerId; }
    public void setOwnerId(Long ownerId) { this.ownerId = ownerId; }
    public String getWalletType() { return walletType; }
    public void setWalletType(String walletType) { this.walletType = walletType; }
    public BigDecimal getTotalEarnings() { return totalEarnings; }
    public void setTotalEarnings(BigDecimal totalEarnings) { this.totalEarnings = totalEarnings; }
    public BigDecimal getAvailableBalance() { return availableBalance; }
    public void setAvailableBalance(BigDecimal availableBalance) { this.availableBalance = availableBalance; }
}
