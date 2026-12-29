package tn.esprit.autoloc.transactionservice.exception;

import tn.esprit.autoloc.transactionservice.dto.ApiErrorResponse;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.LocalDateTime;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(DependencyUnavailableException.class)
    public ResponseEntity<ApiErrorResponse> handleDependency(DependencyUnavailableException exception) {
        return response(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
    }

    @ExceptionHandler({WalletNotFoundException.class, OrderNotFoundException.class, ResourceNotFoundException.class})
    public ResponseEntity<ApiErrorResponse> handleNotFound(RuntimeException exception) {
        return response(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(UntrustedDeliverySourceException.class)
    public ResponseEntity<ApiErrorResponse> handleUntrustedDeliverySource(
            UntrustedDeliverySourceException exception) {
        return response(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler({
            OrderAlreadySettledException.class,
            OrderNotSettleableException.class,
            RefundAlreadyProcessedException.class,
            InvalidPayoutStatusTransitionException.class,
            CommissionRuleInForceException.class,
            DataIntegrityViolationException.class
    })
    public ResponseEntity<ApiErrorResponse> handleConflict(RuntimeException exception) {
        String message = exception instanceof DataIntegrityViolationException
                ? "The operation conflicts with an existing financial record"
                : exception.getMessage();
        return response(HttpStatus.CONFLICT, message);
    }

    @ExceptionHandler({
            InvalidFinancialAmountException.class,
            OrderNotDeliveredException.class,
            InsufficientBalanceException.class,
            IllegalArgumentException.class,
            MethodArgumentNotValidException.class
    })
    public ResponseEntity<ApiErrorResponse> handleBadRequest(Exception exception) {
        String message = exception instanceof MethodArgumentNotValidException validationException
                ? validationException.getBindingResult().getAllErrors().stream()
                        .map(error -> error.getDefaultMessage())
                        .findFirst()
                        .orElse("Request validation failed")
                : exception.getMessage();
        return response(HttpStatus.BAD_REQUEST, message);
    }

    /** Body that is not valid JSON, or a path or query value of the wrong type. */
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiErrorResponse> handleUnreadable(Exception exception) {
        return response(HttpStatus.BAD_REQUEST, exception instanceof MethodArgumentTypeMismatchException mismatch
                ? "Parameter '" + mismatch.getName() + "' has an invalid value"
                : "The request body is missing, is not valid JSON, or contains an unknown value");
    }

    private ResponseEntity<ApiErrorResponse> response(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(new ApiErrorResponse(
                LocalDateTime.now(),
                status.value(),
                status.getReasonPhrase(),
                message
        ));
    }
}
