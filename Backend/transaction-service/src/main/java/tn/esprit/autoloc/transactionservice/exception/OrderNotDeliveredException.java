package tn.esprit.autoloc.transactionservice.exception;

public class OrderNotDeliveredException extends RuntimeException {
    public OrderNotDeliveredException(String message) {
        super(message);
    }
}
