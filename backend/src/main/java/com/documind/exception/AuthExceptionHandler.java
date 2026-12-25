package com.documind.exception;

import com.documind.controller.AuthController;
import com.documind.dto.response.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice(assignableTypes = AuthController.class)
public class AuthExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(AuthExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> validationError(MethodArgumentNotValidException exception) {
        Map<String, String> fields = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors().forEach(
                field -> fields.putIfAbsent(field.getField(), field.getDefaultMessage()));
        return response(HttpStatus.BAD_REQUEST,
                ErrorResponse.create("INVALID_REQUEST", "Please check the submitted fields.", fields));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, HttpMediaTypeNotSupportedException.class})
    ResponseEntity<ErrorResponse> invalidBody() {
        return response(HttpStatus.BAD_REQUEST, ErrorResponse.create("INVALID_REQUEST", "Invalid request body."));
    }

    @ExceptionHandler(DuplicateEmailException.class)
    ResponseEntity<ErrorResponse> duplicateAccount() {
        return response(HttpStatus.CONFLICT,
                ErrorResponse.create("EMAIL_CONFLICT", "An account with this email already exists."));
    }

    @ExceptionHandler(BadCredentialsException.class)
    ResponseEntity<ErrorResponse> invalidCredentials() {
        return response(HttpStatus.UNAUTHORIZED,
                ErrorResponse.create("INVALID_CREDENTIALS", "Invalid email or password."));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> unexpected(Exception exception) {
        ErrorResponse error = ErrorResponse.create("INTERNAL_ERROR", "Authentication could not be completed.");
        LOGGER.error("Authentication failure: requestId={}, exceptionType={}",
                error.requestId(), exception.getClass().getSimpleName());
        return response(HttpStatus.INTERNAL_SERVER_ERROR, error);
    }

    private ResponseEntity<ErrorResponse> response(HttpStatus status, ErrorResponse error) {
        return ResponseEntity.status(status).header("X-Request-Id", error.requestId()).body(error);
    }
}
