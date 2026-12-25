package com.documind.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

@Service
public class JwtService {

    private static final String ISSUER = "documind";

    private final NimbusJwtEncoder encoder;
    private final NimbusJwtDecoder decoder;
    private final long expiresInSeconds;

    public JwtService(
            @Value("${documind.security.jwt.secret}") String base64Secret,
            @Value("${documind.security.jwt.expires-in-seconds}") long expiresInSeconds) {
        byte[] secret;
        try {
            secret = Base64.getDecoder().decode(base64Secret);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("JWT_SECRET must be a valid Base64-encoded key.");
        }
        if (secret.length < 32) {
            throw new IllegalArgumentException("JWT_SECRET must encode at least 32 bytes.");
        }
        if (expiresInSeconds <= 0) {
            throw new IllegalArgumentException("JWT expiration must be positive.");
        }

        SecretKey key = new SecretKeySpec(secret, "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        this.decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        this.decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtIssuerValidator(ISSUER),
                new JwtTimestampValidator(Duration.ZERO),
                this::validateRequiredClaims));
        this.expiresInSeconds = expiresInSeconds;
    }

    public String issueToken(long userId) {
        if (userId <= 0) {
            throw new IllegalArgumentException("User ID must be positive.");
        }
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(Long.toString(userId))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(expiresInSeconds))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public long authenticatedUserId(String token) {
        return Long.parseLong(decoder.decode(token).getSubject());
    }

    public long getExpiresInSeconds() {
        return expiresInSeconds;
    }

    private OAuth2TokenValidatorResult validateRequiredClaims(Jwt jwt) {
        try {
            if (jwt.getExpiresAt() != null && jwt.getIssuedAt() != null
                    && Long.parseLong(jwt.getSubject()) > 0) {
                return OAuth2TokenValidatorResult.success();
            }
        } catch (IllegalArgumentException exception) {
            // Invalid or missing numeric subject.
        }
        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", "Required token claims are invalid.", null));
    }
}
