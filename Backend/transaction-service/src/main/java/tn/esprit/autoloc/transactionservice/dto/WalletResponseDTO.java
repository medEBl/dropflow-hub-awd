package tn.esprit.autoloc.transactionservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

@Schema(description = "Soldes persistés du wallet. Le service ne retourne pas de solde en attente distinct.")
public class WalletResponseDTO {

    @Schema(description = "Identifiant du propriétaire (merchant_id ou supplier_id Keycloak)")
    private String ownerId;
    @Schema(description = "Type du wallet")
    private String walletType;
    @Schema(description = "Gains cumulés calculés par M5")
    private BigDecimal totalEarnings;
    @Schema(description = "Solde actuellement disponible")
    private BigDecimal availableBalance;

    public WalletResponseDTO() {
    }

    public WalletResponseDTO(String ownerId, String walletType, BigDecimal totalEarnings, BigDecimal availableBalance) {
        this.ownerId = ownerId;
        this.walletType = walletType;
        this.totalEarnings = totalEarnings;
        this.availableBalance = availableBalance;
    }

    public String getOwnerId() { return ownerId; }
    public void setOwnerId(String ownerId) { this.ownerId = ownerId; }
    public String getWalletType() { return walletType; }
    public void setWalletType(String walletType) { this.walletType = walletType; }
    public BigDecimal getTotalEarnings() { return totalEarnings; }
    public void setTotalEarnings(BigDecimal totalEarnings) { this.totalEarnings = totalEarnings; }
    public BigDecimal getAvailableBalance() { return availableBalance; }
    public void setAvailableBalance(BigDecimal availableBalance) { this.availableBalance = availableBalance; }
}
