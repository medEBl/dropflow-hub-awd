package tn.esprit.autoloc.transactionservice.exception;

/** A record of M5 that does not exist, or that the caller may not see (HTTP 404). */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
