package tn.esprit.autoloc.transactionservice.exception;

/** The order or its products do not allow a settlement (HTTP 409). */
public class OrderNotSettleableException extends RuntimeException {

    public OrderNotSettleableException(String message) {
        super(message);
    }
}
