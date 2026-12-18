package com.dropwear.m1.exception;

import org.springframework.http.HttpStatus;

/** 400 : requête syntaxiquement valide mais incohérente (règle métier de validation). */
public class BadRequestException extends ApiException {

    public BadRequestException(String code, String message) {
        super(HttpStatus.BAD_REQUEST, code, message);
    }
}
