package com.documind.dto.request;

import com.documind.entity.User;
import com.documind.security.ValidPassword;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Size(max = 100) String displayName,
        @NotBlank @Email @Size(max = 254) String email,
        @ValidPassword String password
) {
    public RegisterRequest {
        if (email != null) {
            email = User.normalizeEmail(email);
        }
    }

    @Override
    public String toString() {
        return "RegisterRequest[redacted]";
    }
}
