/*
 * Maps chat and document validation, ownership, and service failures to safe public API errors.
 */
package com.documind.exception;

import com.documind.dto.response.ErrorResponse;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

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
    @ExceptionHandler({HandlerMethodValidationException.class, ConstraintViolationException.class,
            MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    ResponseEntity<ErrorResponse> invalidParameters() {
        return respond(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Invalid query parameters.", null);
    }

    @ExceptionHandler(InvalidFileException.class)
    ResponseEntity<ErrorResponse> invalidFile(InvalidFileException exception) {
        return switch (exception.getKind()) {
            case INVALID -> respond(HttpStatus.BAD_REQUEST, "INVALID_FILE", exception.getMessage(), null);
            case TOO_LARGE -> respond(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", exception.getMessage(), null);
            case UNSUPPORTED -> respond(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_FILE_TYPE", exception.getMessage(), null);
        };
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ErrorResponse> oversizedMultipart() {
        return respond(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "The file must be at most 10 MB.", null);
    }

    @ExceptionHandler({MissingServletRequestPartException.class, MultipartException.class})
    ResponseEntity<ErrorResponse> invalidMultipart() {
        return respond(HttpStatus.BAD_REQUEST, "INVALID_FILE", "A valid multipart file is required.", null);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ErrorResponse> unsupportedMedia() {
        return respond(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "The request content type is not supported.", null);
    }

    @ExceptionHandler(DocumentLifecycleException.class)
    ResponseEntity<ErrorResponse> documentFailure(DocumentLifecycleException exception) {
        return switch (exception.getKind()) {
            case NOT_FOUND -> respond(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "The requested resource was not found.", null);
            case PROCESSING_CONFLICT -> respond(HttpStatus.CONFLICT, "DOCUMENT_PROCESSING", "The document is still processing.", null);
            case STORAGE_FAILURE -> respond(HttpStatus.INTERNAL_SERVER_ERROR, "DOCUMENT_STORAGE_FAILURE", "The document storage operation failed.", null);
            case RAG_UNAVAILABLE -> respond(HttpStatus.SERVICE_UNAVAILABLE, "RAG_UNAVAILABLE", "The document indexing service is unavailable.", null);
            case RAG_TIMEOUT -> respond(HttpStatus.GATEWAY_TIMEOUT, "RAG_TIMEOUT", "The document indexing service timed out.", null);
            case RAG_REJECTED -> respond(HttpStatus.BAD_GATEWAY, "RAG_REJECTED", "The document indexing service rejected the request.", null);
        };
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
        ErrorResponse error = ErrorResponse.create("INTERNAL_ERROR", "Request could not be completed.");
        LOGGER.error("Request failure: requestId={}, exceptionType={}", error.requestId(), exception.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).header("X-Request-Id", error.requestId()).body(error);
    }

    // Builds a consistent structured error response and correlation header.
    private ResponseEntity<ErrorResponse> respond(HttpStatus status, String code, String message,
                                                  Map<String, String> fields) {
        ErrorResponse error = ErrorResponse.create(code, message, fields);
        return ResponseEntity.status(status).header("X-Request-Id", error.requestId()).body(error);
    }
}
