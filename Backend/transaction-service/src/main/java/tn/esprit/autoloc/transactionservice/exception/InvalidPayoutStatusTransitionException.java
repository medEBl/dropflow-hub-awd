package tn.esprit.autoloc.transactionservice.exception;

public class InvalidPayoutStatusTransitionException extends RuntimeException {

    public InvalidPayoutStatusTransitionException(String message) {
        super(message);
    }
}
