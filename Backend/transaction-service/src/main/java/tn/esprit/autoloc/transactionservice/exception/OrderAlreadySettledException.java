package tn.esprit.autoloc.transactionservice.exception;

public class OrderAlreadySettledException extends RuntimeException {
    public OrderAlreadySettledException(String message) {
        super(message);
    }
}
