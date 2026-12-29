package com.dropflow.support.exception;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.net.URI;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/** Every error leaves M7 as RFC 7807 Problem Details, never with a stack trace (same format as M6). */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final String TYPE_BASE = "https://dropflow-hub.local/problems/";

    @ExceptionHandler(TicketNotFoundException.class)
    public ProblemDetail handleNotFound(TicketNotFoundException ex, HttpServletRequest req) {
        return problem(HttpStatus.NOT_FOUND, "ticket-not-found", "Ticket not found", ex.getMessage(), req.getRequestURI());
    }

    @ExceptionHandler(NotificationNotFoundException.class)
    public ProblemDetail handleNoNotification(NotificationNotFoundException ex, HttpServletRequest req) {
        return problem(HttpStatus.NOT_FOUND, "notification-not-found", "Notification not found", ex.getMessage(), req.getRequestURI());
    }

    @ExceptionHandler(TicketClosedException.class)
    public ProblemDetail handleClosed(TicketClosedException ex, HttpServletRequest req) {
        return problem(HttpStatus.CONFLICT, "ticket-closed", "Ticket closed", ex.getMessage(), req.getRequestURI());
    }

    @ExceptionHandler(TicketAnsweredException.class)
    public ProblemDetail handleAnswered(TicketAnsweredException ex, HttpServletRequest req) {
        return problem(HttpStatus.CONFLICT, "ticket-answered", "Ticket already answered", ex.getMessage(), req.getRequestURI());
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ProblemDetail handleConcurrentUpdate(OptimisticLockingFailureException ex, HttpServletRequest req) {
        return problem(HttpStatus.CONFLICT, "concurrent-modification", "Concurrent modification",
                "The ticket was modified by someone else; reload it and retry", req.getRequestURI());
    }

    @ExceptionHandler(MissingMerchantException.class)
    public ProblemDetail handleMissingMerchant(MissingMerchantException ex, HttpServletRequest req) {
        return validation(Map.of("merchantId", "must not be blank"), req.getRequestURI());
    }

    /** e.g. ?status=FOO or ?source=M9 */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest req) {
        Class<?> type = ex.getRequiredType();
        String expected = type == null ? "a valid value"
                : type.isEnum() ? "one of " + Arrays.toString(type.getEnumConstants()) : type.getSimpleName();
        return problem(HttpStatus.BAD_REQUEST, "invalid-parameter", "Invalid parameter",
                "Parameter '" + ex.getName() + "' has invalid value '" + ex.getValue() + "'; expected " + expected,
                req.getRequestURI());
    }

    /** Last resort: log the cause server-side, return a generic 500 without internals. */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex, HttpServletRequest req) {
        log.error("Unexpected error", ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "internal-error", "Internal server error",
                "An unexpected error occurred", req.getRequestURI());
    }

    /** 400 on @Valid body: one entry per invalid field. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        return ResponseEntity.badRequest().body(validation(errors, path(request)));
    }

    /** 400 on malformed JSON or unknown enum value in the body. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        return ResponseEntity.badRequest().body(problem(HttpStatus.BAD_REQUEST, "malformed-request", "Malformed request body",
                "The request body is missing, is not valid JSON, or contains an unknown enum value", path(request)));
    }

    private static ProblemDetail validation(Map<String, String> errors, String path) {
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "validation-error", "Validation failed",
                "The request body contains invalid fields", path);
        pd.setProperty("errors", errors);
        return pd;
    }

    private static ProblemDetail problem(HttpStatus status, String type, String title, String detail, String path) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setType(URI.create(TYPE_BASE + type));
        pd.setTitle(title);
        pd.setInstance(URI.create(path));
        pd.setProperty("timestamp", Instant.now());
        return pd;
    }

    private static String path(WebRequest request) {
        return request instanceof ServletWebRequest web ? web.getRequest().getRequestURI() : "/";
    }
}
