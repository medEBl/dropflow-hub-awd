package tn.esprit.autoloc.transactionservice.exception;

/** M1 or M3 did not answer: the settlement must be retried later (HTTP 503). */
public class DependencyUnavailableException extends RuntimeException {

    public DependencyUnavailableException(String message) {
        super(message);
    }
}
