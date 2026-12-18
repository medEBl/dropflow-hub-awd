package com.dropflow.m2.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Erreurs au format RFC 7807 (ProblemDetail), comme les autres services DropFlow Hub. */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(ApiExceptions.NotFound.class)
    ProblemDetail notFound(ApiExceptions.NotFound e) {
        return problem(HttpStatus.NOT_FOUND, "Ressource introuvable", e.getMessage());
    }

    @ExceptionHandler(ApiExceptions.Conflict.class)
    ProblemDetail conflict(ApiExceptions.Conflict e) {
        return problem(HttpStatus.CONFLICT, "Conflit métier", e.getMessage());
    }

    @ExceptionHandler(ApiExceptions.InvalidSignature.class)
    ProblemDetail invalidSignature(ApiExceptions.InvalidSignature e) {
        return problem(HttpStatus.UNAUTHORIZED, "Signature du webhook refusée", e.getMessage());
    }

    @ExceptionHandler(ApiExceptions.BadPayload.class)
    ProblemDetail badPayload(ApiExceptions.BadPayload e) {
        return problem(HttpStatus.BAD_REQUEST, "Payload invalide", e.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
