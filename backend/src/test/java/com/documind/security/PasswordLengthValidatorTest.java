package com.documind.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordLengthValidatorTest {

    private final PasswordLengthValidator validator = new PasswordLengthValidator();

    @Test
    void validatesUtf8BytesRatherThanCharacterCount() {
        assertThat(validator.isValid("12345678", null)).isTrue();
        assertThat(validator.isValid("é".repeat(4), null)).isTrue();
        assertThat(validator.isValid("é".repeat(36), null)).isTrue();
        assertThat(validator.isValid("é".repeat(37), null)).isFalse();
        assertThat(validator.isValid("1234567", null)).isFalse();
        assertThat(validator.isValid("a".repeat(73), null)).isFalse();
        assertThat(validator.isValid(null, null)).isFalse();
    }
}
