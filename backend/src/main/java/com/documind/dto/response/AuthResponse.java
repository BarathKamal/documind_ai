package com.documind.dto.response;

public record AuthResponse(String token, String tokenType, long expiresIn, UserProfile user) {

    public record UserProfile(Long id, String displayName, String email) {
    }
}
