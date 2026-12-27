/*
 * Signals that an authenticated user exceeded the configured chat request limit.
 */
package com.documind.exception;

public class RateLimitException extends RuntimeException {
    private final long retryAfterSeconds;

    // Creates the rate limit failure with the number of seconds until retry is allowed.
    public RateLimitException(long retryAfterSeconds) {
        super("Chat request limit exceeded.");
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }

    // Returns a positive Retry-After duration in seconds.
    public long getRetryAfterSeconds() { return retryAfterSeconds; }
}
