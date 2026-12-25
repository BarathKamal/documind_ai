package com.documind.service;

import com.documind.dto.request.LoginRequest;
import com.documind.dto.request.RegisterRequest;
import com.documind.dto.response.AuthResponse;
import com.documind.entity.User;
import com.documind.exception.DuplicateEmailException;
import com.documind.repository.UserRepository;
import com.documind.security.JwtService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder,
                       AuthenticationManager authenticationManager, JwtService jwtService) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (users.existsByEmail(request.email())) {
            throw new DuplicateEmailException();
        }

        User user = new User(request.email(), request.displayName().strip(),
                passwordEncoder.encode(request.password()));
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            // MySQL also enforces uniqueness when two registrations race.
            if (exception.getMostSpecificCause() instanceof SQLException sqlException
                    && sqlException.getErrorCode() == 1062) {
                throw new DuplicateEmailException();
            }
            throw exception;
        }
        return authenticatedResponse(user);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        authenticationManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(
                request.email(), request.password()));
        User user = users.findByEmail(request.email())
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));
        return authenticatedResponse(user);
    }

    private AuthResponse authenticatedResponse(User user) {
        AuthResponse.UserProfile profile = new AuthResponse.UserProfile(
                user.getId(), user.getDisplayName(), user.getEmail());
        return new AuthResponse(jwtService.issueToken(user.getId()), "Bearer",
                jwtService.getExpiresInSeconds(), profile);
    }
}
