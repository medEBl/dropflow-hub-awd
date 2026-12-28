package tn.esprit.autoloc.transactionservice.dto;

import jakarta.validation.constraints.Size;

/** Optional note of the financial agent. */
public record PayoutDecisionDTO(@Size(max = 500) String note) {
}
