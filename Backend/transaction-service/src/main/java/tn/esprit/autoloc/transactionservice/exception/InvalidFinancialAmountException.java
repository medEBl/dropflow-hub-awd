package tn.esprit.autoloc.transactionservice.exception;

public class InvalidFinancialAmountException extends RuntimeException {
    public InvalidFinancialAmountException(String message) {
        super(message);
    }
}
