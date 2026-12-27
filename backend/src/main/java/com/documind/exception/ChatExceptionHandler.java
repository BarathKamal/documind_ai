/*
 * Maps chat validation, ownership, and RAG failures to safe public API errors.
 */
package com.documind.exception;

import com.documind.dto.response.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

import java.util.Map;

@RestControllerAdvice
public class ChatExceptionHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(ChatExceptionHandler.class);

    // Returns field-level validation details without echoing submitted question content.
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> invalidBody(MethodArgumentNotValidException exception) {
        var fields = new java.util.LinkedHashMap<String, String>();
        exception.getBindingResult().getFieldErrors().forEach(error -> fields.putIfAbsent(
                error.getField(), error.getDefaultMessage()));
        return respond(HttpStatus.BAD_REQUEST, "INVALID_QUESTION", "Please check the submitted fields.", fields);
    }

    // Maps invalid pagination and query parameters to a structured client error.
    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ErrorResponse> invalidParameters() {
        return respond(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Invalid query parameters.", null);
    }

    // Hides missing resources and ownership mismatches behind the same response.
    @ExceptionHandler(ChatResourceException.class)
    ResponseEntity<ErrorResponse> chatResource(ChatResourceException exception) {
        if (exception.getKind() == ChatResourceException.Kind.DOCUMENT_NOT_READY) {
            return respond(HttpStatus.CONFLICT, "DOCUMENT_NOT_READY", "The selected document is not ready.", null);
        }
        return respond(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested resource was not found.", null);
    }

    // Converts RAG availability failures without exposing upstream response content.
    @ExceptionHandler(RagServiceException.class)
    ResponseEntity<ErrorResponse> ragFailure(RagServiceException exception) {
        if (exception.getFailure() == RagServiceException.Failure.TIMEOUT) {
            return respond(HttpStatus.GATEWAY_TIMEOUT, "RAG_TIMEOUT", "The answer service timed out.", null);
        }
        if (exception.getFailure() == RagServiceException.Failure.REJECTED) {
            return respond(HttpStatus.BAD_GATEWAY, "RAG_REJECTED", "The answer service rejected the request.", null);
        }
        return respond(HttpStatus.SERVICE_UNAVAILABLE, "RAG_UNAVAILABLE", "The answer service is unavailable.", null);
    }

    // Returns a structured rate-limit response with the required retry delay header.
    @ExceptionHandler(RateLimitException.class)
    ResponseEntity<ErrorResponse> rateLimited(RateLimitException exception) {
        ErrorResponse error = ErrorResponse.create("RATE_LIMIT_EXCEEDED", "Too many chat requests. Please retry later.");
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header("Retry-After", Long.toString(exception.getRetryAfterSeconds()))
                .header("X-Request-Id", error.requestId()).body(error);
    }

    // Logs only request correlation and exception type for unexpected failures.
    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> unexpected(Exception exception) {
        ErrorResponse error = ErrorResponse.create("INTERNAL_ERROR", "Chat request could not be completed.");
        LOGGER.error("Chat failure: requestId={}, exceptionType={}", error.requestId(), exception.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).header("X-Request-Id", error.requestId()).body(error);
    }

    // Builds a consistent structured error response and correlation header.
    private ResponseEntity<ErrorResponse> respond(HttpStatus status, String code, String message,
                                                  Map<String, String> fields) {
        ErrorResponse error = ErrorResponse.create(code, message, fields);
        return ResponseEntity.status(status).header("X-Request-Id", error.requestId()).body(error);
    }
}
