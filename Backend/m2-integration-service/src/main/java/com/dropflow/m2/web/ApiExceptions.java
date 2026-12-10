package com.dropflow.m2.web;

/** Exceptions métier traduites en codes HTTP par ApiExceptionHandler. */
public final class ApiExceptions {

    private ApiExceptions() {
    }

    /** 404 */
    public static class NotFound extends RuntimeException {
        public NotFound(String message) {
            super(message);
        }
    }

    /** 409 */
    public static class Conflict extends RuntimeException {
        public Conflict(String message) {
            super(message);
        }
    }

    /** 401 : signature HMAC absente ou fausse. */
    public static class InvalidSignature extends RuntimeException {
        public InvalidSignature(String message) {
            super(message);
        }
    }

    /** 400 : corps illisible ou incomplet. */
    public static class BadPayload extends RuntimeException {
        public BadPayload(String message) {
            super(message);
        }
    }
}
