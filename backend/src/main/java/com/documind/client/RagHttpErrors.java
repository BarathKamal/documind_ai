/*
 * Maps Spring RestClient failures to the existing safe RAG failure categories.
 * All internal RAG clients reuse these mappings without returning upstream bodies,
 * infrastructure details or credentials to public callers.
 */
package com.documind.client;

import com.documind.exception.RagServiceException;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.ResourceAccessException;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.concurrent.TimeoutException;

final class RagHttpErrors {
    private RagHttpErrors() { }

    // Map internal HTTP response errors to the same categories used by the chat client.
    static RagServiceException fromResponse(HttpStatusCode status) {
        if (status.value() == 504 || status.value() == 408) {
            return new RagServiceException(RagServiceException.Failure.TIMEOUT);
        }
        if (status.is4xxClientError()) {
            return new RagServiceException(RagServiceException.Failure.REJECTED);
        }
        return new RagServiceException(RagServiceException.Failure.UNAVAILABLE);
    }

    // Keep connection failures separate from timeout failures, even when nested by the HTTP client.
    static RagServiceException fromTransport(ResourceAccessException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException
                    || cause instanceof TimeoutException) {
                return new RagServiceException(RagServiceException.Failure.TIMEOUT);
            }
        }
        return new RagServiceException(RagServiceException.Failure.UNAVAILABLE);
    }
}
