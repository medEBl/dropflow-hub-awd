package com.dropflow.echangesservice.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;

import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Every error leaves the service as RFC 7807 Problem Details (application/problem+json),
 * never with a stack trace. Spring MVC's own errors (404 route, 405, 415...) are
 * handled by ResponseEntityExceptionHandler in the same format.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final String TYPE_BASE = "https://dropflow-hub.local/problems/";

    @ExceptionHandler(ExchangeNotFoundException.class)
    public ProblemDetail handleNotFound(ExchangeNotFoundException ex, HttpServletRequest req) {
        ProblemDetail pd = problem(HttpStatus.NOT_FOUND, "exchange-not-found", "Exchange request not found", ex.getMessage(), req.getRequestURI());
        pd.setProperty("exchangeId", ex.getExchangeId());
        return pd;
    }

    @ExceptionHandler(InvalidStateTransitionException.class)
    public ProblemDetail handleInvalidTransition(InvalidStateTransitionException ex, HttpServletRequest req) {
        ProblemDetail pd = problem(HttpStatus.CONFLICT, "invalid-state-transition", "Invalid state transition", ex.getMessage(), req.getRequestURI());
        pd.setProperty("exchangeId", ex.getExchangeId());
        pd.setProperty("currentStatus", ex.getCurrentStatus());
        pd.setProperty("targetStatus", ex.getTargetStatus());
        return pd;
    }

    @ExceptionHandler(ExchangeLockedException.class)
    public ProblemDetail handleLocked(ExchangeLockedException ex, HttpServletRequest req) {
        return problem(HttpStatus.CONFLICT, "exchange-locked", "Exchange locked", ex.getMessage(), req.getRequestURI());
    }

    @ExceptionHandler(DuplicateExchangeException.class)
    public ProblemDetail handleDuplicate(DuplicateExchangeException ex, HttpServletRequest req) {
        return problem(HttpStatus.CONFLICT, "duplicate-exchange", "Duplicate exchange request", ex.getMessage(), req.getRequestURI());
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ProblemDetail handleConcurrentUpdate(ObjectOptimisticLockingFailureException ex, HttpServletRequest req) {
        return problem(HttpStatus.CONFLICT, "concurrent-modification", "Concurrent modification",
                "The exchange request was modified by someone else; reload it and retry", req.getRequestURI());
    }

    @ExceptionHandler(OrderNotEligibleException.class)
    public ProblemDetail handleOrderNotEligible(OrderNotEligibleException ex, HttpServletRequest req) {
        ProblemDetail pd = problem(ex.getStatus(), "order-not-eligible", "Order not eligible for exchange", ex.getMessage(), req.getRequestURI());
        pd.setProperty("orderId", ex.getOrderId());
        pd.setProperty("productId", ex.getProductId());
        pd.setProperty("reason", ex.getCheck());
        return pd;
    }

    @ExceptionHandler(ReplacementUnavailableException.class)
    public ProblemDetail handleReplacementUnavailable(ReplacementUnavailableException ex, HttpServletRequest req) {
        ProblemDetail pd = problem(HttpStatus.CONFLICT, "replacement-unavailable", "Replacement out of stock", ex.getMessage(), req.getRequestURI());
        pd.setProperty("productId", ex.getProductId());
        pd.setProperty("requested", ex.getRequested());
        pd.setProperty("stock", ex.getStock());
        return pd;
    }

    @ExceptionHandler(ReplacementSizeRequiredException.class)
    public ProblemDetail handleReplacementSizeRequired(ReplacementSizeRequiredException ex, HttpServletRequest req) {
        ProblemDetail pd = problem(HttpStatus.CONFLICT, "replacement-size-required", "Replacement size required", ex.getMessage(), req.getRequestURI());
        pd.setProperty("productId", ex.getProductId());
        return pd;
    }

    @ExceptionHandler(DependencyUnavailableException.class)
    public ProblemDetail handleDependencyUnavailable(DependencyUnavailableException ex, HttpServletRequest req) {
        ProblemDetail pd = problem(HttpStatus.SERVICE_UNAVAILABLE, "dependency-unavailable", "Dependency unavailable", ex.getMessage(), req.getRequestURI());
        pd.setProperty("dependency", ex.getDependency());
        return pd;
    }

    /** ?status=FOO or /api/exchanges/abc */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest req) {
        String expected = ex.getRequiredType() == null ? "a valid value" : ex.getRequiredType().getSimpleName();
        if (ex.getRequiredType() != null && ex.getRequiredType().isEnum()) {
            expected = "one of " + java.util.Arrays.toString(ex.getRequiredType().getEnumConstants());
        }
        return problem(HttpStatus.BAD_REQUEST, "invalid-parameter", "Invalid parameter",
                "Parameter '" + ex.getName() + "' has invalid value '" + ex.getValue() + "'; expected " + expected, req.getRequestURI());
    }

    /** Last resort: log the cause server-side, return a generic 500 without internals. */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex, HttpServletRequest req) {
        log.error("Unexpected error", ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "internal-error", "Internal server error",
                "An unexpected error occurred", req.getRequestURI());
    }

    /** Actor field missing and no token to take it from (security disabled): same shape as a validation error. */
    @ExceptionHandler(MissingActorException.class)
    public ProblemDetail handleMissingActor(MissingActorException ex, HttpServletRequest req) {
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "validation-error", "Validation failed",
                "The request body contains invalid fields", req.getRequestURI());
        pd.setProperty("errors", Map.of(ex.getField(), "must not be blank"));
        return pd;
    }

    /** 400 on @Valid body: one entry per invalid field. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(fe.getField(), fe.getDefaultMessage());
        }
        for (ObjectError ge : ex.getBindingResult().getGlobalErrors()) {
            errors.putIfAbsent(ge.getObjectName(), ge.getDefaultMessage());
        }
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "validation-error", "Validation failed",
                "The request body contains invalid fields", path(request));
        pd.setProperty("errors", errors);
        return ResponseEntity.badRequest().body(pd);
    }

    /** 400 on malformed JSON or unknown enum value in the body. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "malformed-request", "Malformed request body",
                "The request body is missing, is not valid JSON, or contains an unknown enum value", path(request));
        return ResponseEntity.badRequest().body(pd);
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
        return request instanceof ServletWebRequest swr ? swr.getRequest().getRequestURI() : "/";
    }
}
