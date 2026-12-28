package com.dropflow.echangesservice.exception;

/**
 * 503: a downstream service needed to complete the action is unreachable
 * (e.g. commandes-service when approving an UNVERIFIED request, or the broker). Used from S6 on.
 */
public class DependencyUnavailableException extends RuntimeException {

    private final String dependency;

    public DependencyUnavailableException(String dependency, String message) {
        super(message);
        this.dependency = dependency;
    }

    public String getDependency() {
        return dependency;
    }
}
