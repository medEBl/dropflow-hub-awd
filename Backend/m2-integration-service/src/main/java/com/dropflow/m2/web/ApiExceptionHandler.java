package com.dropflow.m2.web;

import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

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

    /** Deux demandes au même moment (même domaine, ou commande reçue pendant une suppression) : la base refuse la seconde. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail databaseConflict(DataIntegrityViolationException e) {
        return problem(HttpStatus.CONFLICT, "Conflit métier", "La boutique vient de changer : actualisez puis réessayez");
    }

    /** Champ manquant ou invalide : le message dit lequel. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidFields(MethodArgumentNotValidException e) {
        return problem(HttpStatus.BAD_REQUEST, "Champs invalides", e.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + " : " + error.getDefaultMessage()).collect(Collectors.joining(", ")));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail unreadable(HttpMessageNotReadableException e) {
        return problem(HttpStatus.BAD_REQUEST, "Corps illisible", "Le corps de la requête est vide, mal écrit, ou contient une valeur inconnue");
    }

    /** Identifiant ou filtre mal écrit, ex. /shops/abc ou ?status=XYZ. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ProblemDetail badParameter(MethodArgumentTypeMismatchException e) {
        return problem(HttpStatus.BAD_REQUEST, "Paramètre invalide", "La valeur du paramètre « " + e.getName() + " » n'est pas valide");
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
