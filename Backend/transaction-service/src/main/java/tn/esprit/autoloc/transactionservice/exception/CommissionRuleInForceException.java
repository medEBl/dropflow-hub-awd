package tn.esprit.autoloc.transactionservice.exception;

/** A rule that has started may explain past settlements: it can no longer change (HTTP 409). */
public class CommissionRuleInForceException extends RuntimeException {

    public CommissionRuleInForceException(Long id) {
        super("Commission rule " + id + " has already started: add a new rule instead");
    }
}
