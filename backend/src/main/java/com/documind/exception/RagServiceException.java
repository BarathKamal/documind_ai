/*
 * Signals a safe, classified failure while calling the internal RAG service.
 */
package com.documind.exception;

public class RagServiceException extends RuntimeException {
    public enum Failure { UNAVAILABLE, TIMEOUT, REJECTED, INVALID_RESPONSE }

    private final Failure failure;

    // Creates a classified RAG failure without retaining upstream response details.
    public RagServiceException(Failure failure) {
        super("RAG service request failed: " + failure.name());
        this.failure = failure;
    }

    // Returns the failure category for safe HTTP error mapping.
    public Failure getFailure() { return failure; }
}
