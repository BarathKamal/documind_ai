package com.documind.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private final byte[] signingKey = new SecureRandom().generateSeed(32);
    private final JwtService jwtService = new JwtService(Base64.getEncoder().encodeToString(signingKey), 3600);

    @Test
    void issuesSignedTokensWithTheConfiguredLifetimeAndUserId() {
        String token = jwtService.issueToken(101);
        assertThat(jwtService.authenticatedUserId(token)).isEqualTo(101);
        assertThat(jwtService.getExpiresInSeconds()).isEqualTo(3600);
    }

    @Test
    void rejectsWrongSignatureAndMalformedToken() {
        JwtService other = new JwtService(Base64.getEncoder().encodeToString(
                new SecureRandom().generateSeed(32)), 3600);
        assertThatThrownBy(() -> jwtService.authenticatedUserId(other.issueToken(101)))
                .isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> jwtService.authenticatedUserId("invalid.token"))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsExpiredTokensAndWrongIssuerOrSubject() {
        Instant now = Instant.now();
        assertThatThrownBy(() -> jwtService.authenticatedUserId(
                signedToken("documind", "101", now.minusSeconds(60), now.minusSeconds(1))))
                .isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> jwtService.authenticatedUserId(
                signedToken("another-service", "101", now, now.plusSeconds(60))))
                .isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> jwtService.authenticatedUserId(
                signedToken("documind", "-1", now, now.plusSeconds(60))))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThatIllegalArgumentException().isThrownBy(() -> new JwtService("not-base64!", 3600));
        assertThatIllegalArgumentException().isThrownBy(() -> new JwtService("c2hvcnQ=", 3600));
        assertThatIllegalArgumentException().isThrownBy(
                () -> new JwtService(Base64.getEncoder().encodeToString(signingKey), 0));
    }

    private String signedToken(String issuer, String subject, Instant issuedAt, Instant expiresAt) {
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(
                new ImmutableSecret<>(new SecretKeySpec(signingKey, "HmacSHA256")));
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(issuer).subject(subject)
                .issuedAt(issuedAt).expiresAt(expiresAt).build();
        return encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
}
