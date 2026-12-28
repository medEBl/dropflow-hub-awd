package tn.esprit.autoloc.transactionservice.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** Sent to M7 when a merchant's wallet is credited. The id is stable, so M7 logs the event once. */
public record ProfitCreditedEvent(String eventId, String event, Instant timestamp, Long orderId, String merchantId,
                                  BigDecimal netProfitAdded, BigDecimal newAvailableBalance) {

    public static ProfitCreditedEvent of(Long orderId, String merchantId, BigDecimal added, BigDecimal balance) {
        return new ProfitCreditedEvent("m5-profit-" + orderId, "PROFIT_CREDITED", Instant.now(), orderId, merchantId,
                added, balance);
    }
}
