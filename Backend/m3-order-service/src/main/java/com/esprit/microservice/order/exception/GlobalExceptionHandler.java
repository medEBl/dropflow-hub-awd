package com.esprit.microservice.order.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.stream.Collectors;

// Intercepte les exceptions de tous les controleurs et les transforme en reponse HTTP propre
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BadRequestException.class)
    public ProblemDetail handleBadRequest(BadRequestException ex) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleNotFound(ResourceNotFoundException ex) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(ConflictException.class)
    public ProblemDetail handleConflict(ConflictException ex) {
        return build(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(ServiceUnavailableException.class)
    public ProblemDetail handleUnavailable(ServiceUnavailableException ex) {
        return build(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
    }

    // @Valid a detecte une donnee invalide dans le corps de la requete
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> e.getField() + " : " + e.getDefaultMessage())
                .collect(Collectors.joining(", "));
        return build(HttpStatus.BAD_REQUEST, message);
    }

    // JSON illisible ou valeur d'enum inconnue dans le corps
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadable(HttpMessageNotReadableException ex) {
        return build(HttpStatus.BAD_REQUEST, "Corps de la requete invalide ou illisible");
    }

    // Parametre d'URL manquant ou de mauvais type (ex : ?status=XYZ)
    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ProblemDetail handleBadParameter(Exception ex) {
        return build(HttpStatus.BAD_REQUEST, "Parametre invalide ou manquant : " + ex.getMessage());
    }

    // La meme commande est modifiee en meme temps par une autre requete (verrou MySQL) : on peut reessayer
    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ProblemDetail handleLock(PessimisticLockingFailureException ex) {
        return build(HttpStatus.CONFLICT, "La commande est en cours de modification par une autre requete, reessayez");
    }

    // Toute autre erreur : meme format JSON que les autres, sans detail technique pour le client
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleOther(Exception ex) {
        // Erreurs HTTP standard de Spring (route inconnue 404, methode non permise 405...) : on garde leur code
        if (ex instanceof org.springframework.web.ErrorResponse spring) {
            HttpStatus status = HttpStatus.valueOf(spring.getStatusCode().value());
            return build(status, status.getReasonPhrase());
        }
        log.error("Erreur inattendue", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur interne du serveur");
    }

    // Format standard "Problem Details" (RFC 9457). Spring ajoute "instance" (le chemin appele) et le type
    // application/problem+json ; "title" est le nom du code HTTP.
    private ProblemDetail build(HttpStatus status, String detail) {
        return ProblemDetail.forStatusAndDetail(status, detail);
    }
}
