package com.dropwear.m1.web;

import java.util.List;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.dropwear.m1.exception.ApiException;
import com.dropwear.m1.exception.InsufficientStockException;

/**
 * Gestion centralisée des erreurs : réponses RFC 7807 (application/problem+json) avec un « code » applicatif stable.
 * Étend {@link ResponseEntityExceptionHandler} : les exceptions Spring MVC standard (404, 405, 415, JSON illisible…)
 * gardent leur statut HTTP correct.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(InsufficientStockException.class)
    ProblemDetail handleInsufficientStock(InsufficientStockException e) {
        ProblemDetail problem = problem(e.getStatus(), "Stock insuffisant", e.getMessage(), e.getCode());
        problem.setProperty("variantSku", e.getVariantSku());
        problem.setProperty("requestedQty", e.getRequestedQty());
        problem.setProperty("availableStock", e.getAvailableQty());
        return problem;
    }

    @ExceptionHandler(ApiException.class)
    ProblemDetail handleApi(ApiException e) {
        return problem(e.getStatus(), titleOf(e.getStatus()), e.getMessage(), e.getCode());
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        List<String> errors = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + " : " + f.getDefaultMessage())
                .sorted()
                .toList();
        List<String> globalErrors = e.getBindingResult().getGlobalErrors().stream()
                .map(g -> g.getObjectName() + " : " + g.getDefaultMessage()).toList();
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, "Requête invalide",
                "Validation du corps de la requête échouée", "VALIDATION_ERROR");
        problem.setProperty("errors", errors.isEmpty() ? globalErrors : errors);
        return createResponseEntity(problem, headers, HttpStatus.BAD_REQUEST, request);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem
                && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
            problem.setProperty("code", statusCode.value() == 400 ? "MALFORMED_REQUEST" : "HTTP_" + statusCode.value());
        }
        return response;
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ProblemDetail handleConstraintViolation(ConstraintViolationException e) {
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, "Requête invalide", "Paramètres invalides", "VALIDATION_ERROR");
        problem.setProperty("errors", e.getConstraintViolations().stream()
                .map(v -> v.getPropertyPath() + " : " + v.getMessage()).sorted().toList());
        return problem;
    }

    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail handleAccessDenied(AccessDeniedException e) {
        return problem(HttpStatus.FORBIDDEN, "Accès refusé", "Rôle insuffisant pour cette opération", "FORBIDDEN");
    }

    @ExceptionHandler(DataAccessException.class)
    ProblemDetail handleDataAccess(DataAccessException e) {
        log.error("event=database_error reason={}", e.toString(), e);
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Base de données indisponible",
                "Le service de stockage est temporairement indisponible, réessayez", "DATABASE_UNAVAILABLE");
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception e) {
        log.error("event=unexpected_error reason={}", e.toString(), e);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur interne", "Une erreur inattendue s'est produite", "INTERNAL_ERROR");
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail, String code) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setProperty("code", code);
        return problem;
    }

    private static String titleOf(HttpStatus status) {
        return switch (status) {
            case NOT_FOUND -> "Ressource introuvable";
            case CONFLICT -> "Conflit métier";
            case FORBIDDEN -> "Accès refusé";
            case BAD_REQUEST -> "Requête invalide";
            default -> status.getReasonPhrase();
        };
    }
}
