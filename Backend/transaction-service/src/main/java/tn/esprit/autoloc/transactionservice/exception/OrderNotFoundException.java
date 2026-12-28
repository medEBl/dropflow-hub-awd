package tn.esprit.autoloc.transactionservice.exception;

/** M3 does not know this order (HTTP 404). */
public class OrderNotFoundException extends RuntimeException {

    public OrderNotFoundException(String message) {
        super(message);
    }
}
