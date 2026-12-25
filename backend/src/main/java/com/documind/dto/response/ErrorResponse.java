package com.documind.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(String code, String message, String requestId, Map<String, String> fieldErrors) {

    public static ErrorResponse create(String code, String message) {
        return create(code, message, null);
    }

    public static ErrorResponse create(String code, String message, Map<String, String> fieldErrors) {
        return new ErrorResponse(code, message, UUID.randomUUID().toString(), fieldErrors);
    }
}
