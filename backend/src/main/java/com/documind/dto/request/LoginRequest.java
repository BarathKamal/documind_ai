package com.documind.dto.request;

import com.documind.entity.User;
import com.documind.security.ValidPassword;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @ValidPassword String password
) {
    public LoginRequest {
        if (email != null) {
            email = User.normalizeEmail(email);
        }
    }

    @Override
    public String toString() {
        return "LoginRequest[redacted]";
    }
}
