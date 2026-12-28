package tn.esprit.autoloc.transactionservice.exception;

public class UntrustedDeliverySourceException extends RuntimeException {

    public UntrustedDeliverySourceException() {
        super("A trusted order-delivery source is required");
    }
}
