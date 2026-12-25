package com.documind.integration;

import com.documind.entity.User;
import com.documind.repository.UserRepository;
import com.documind.security.AuthenticatedUser;
import com.documind.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(AuthenticationIT.TestRoutes.class)
class AuthenticationIT {

    private static final String PASSWORD = "ExampleOnly123!";
    private static final byte[] SIGNING_KEY = new SecureRandom().generateSeed(32);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @DynamicPropertySource
    static void securityProperties(DynamicPropertyRegistry registry) {
        String secret = Base64.getEncoder().encodeToString(SIGNING_KEY);
        registry.add("documind.security.jwt.secret", () -> secret);
        registry.add("documind.security.jwt.expires-in-seconds", () -> 900);
    }

    @Test
    void registersNormalizesEmailAndPersistsOnlyBcryptHash() throws Exception {
        JsonNode response = register("  Alice@Example.test  ", PASSWORD);
        long id = response.path("user").path("id").asLong();
        assertThat(response.path("tokenType").asText()).isEqualTo("Bearer");
        assertThat(response.path("expiresIn").asLong()).isEqualTo(900);
        assertThat(response.path("user").path("email").asText()).isEqualTo("alice@example.test");
        assertThat(response.path("user").path("displayName").asText()).isEqualTo("Alice");
        assertThat(jwtService.authenticatedUserId(response.path("token").asText())).isEqualTo(id);

        User saved = users.findByEmail("alice@example.test").orElseThrow();
        assertThat(saved.getPasswordHash()).startsWith("$2").isNotEqualTo(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, saved.getPasswordHash())).isTrue();
        assertThat(response.toString()).doesNotContain("passwordHash", PASSWORD, saved.getPasswordHash());
    }

    @Test
    void rejectsDuplicateNormalizedEmail() throws Exception {
        register("alice@example.test", PASSWORD);
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registrationBody(" ALICE@EXAMPLE.TEST ", PASSWORD)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_CONFLICT"))
                .andExpect(jsonPath("$.requestId").isNotEmpty());
    }

    @Test
    void logsInWithCorrectPasswordAndIssuesToken() throws Exception {
        JsonNode registration = register("alice@example.test", PASSWORD);
        long id = registration.path("user").path("id").asLong();
        String response = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(" ALICE@example.test ", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.id").value(id))
                .andExpect(jsonPath("$.user.email").value("alice@example.test"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andReturn().getResponse().getContentAsString();
        assertThat(jwtService.authenticatedUserId(objectMapper.readTree(response).path("token").asText()))
                .isEqualTo(id);
    }

    @Test
    void returnsSameGenericErrorForUnknownAccountAndIncorrectPassword() throws Exception {
        register("alice@example.test", PASSWORD);
        for (String email : new String[]{"alice@example.test", "unknown@example.test"}) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(loginBody(email, "WrongPassword123")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                    .andExpect(jsonPath("$.message").value("Invalid email or password."))
                    .andExpect(jsonPath("$.requestId").isNotEmpty());
        }
    }

    @Test
    void validatesRegistrationAndLoginPayloadsWithoutEchoingCredentials() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registrationBody("invalid-email", "short")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.email").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.password").isNotEmpty())
                .andExpect(jsonPath("$.requestId").isNotEmpty());
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registrationBody("alice@example.test", "é".repeat(37))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.password").isNotEmpty());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.email").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.password").isNotEmpty());
        assertThat(users.existsByEmail("alice@example.test")).isFalse();
    }

    @Test
    void protectsRoutesAndUsesTheAuthenticatedUserId() throws Exception {
        JsonNode registration = register("alice@example.test", PASSWORD);
        String token = registration.path("token").asText();
        long id = registration.path("user").path("id").asLong();

        mvc.perform(get("/api/documents"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(get("/test/protected").header(HttpHeaders.AUTHORIZATION, "Bearer malformed"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.requestId").isNotEmpty());
        String wrongSignature = new JwtService(Base64.getEncoder().encodeToString(
                new SecureRandom().generateSeed(32)), 900).issueToken(id);
        mvc.perform(get("/test/protected").header(HttpHeaders.AUTHORIZATION, "Bearer " + wrongSignature))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/test/protected").header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken(id)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/test/protected").param("userId", "999").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(id));
        mvc.perform(get("/test/protected"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void publicAuthRoutesRemainUsableWhenOldBearerTokenIsInvalid() throws Exception {
        mvc.perform(post("/api/auth/register").header(HttpHeaders.AUTHORIZATION, "Bearer old-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationBody("alice@example.test", PASSWORD)))
                .andExpect(status().isCreated());
    }

    private String expiredToken(long userId) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer("documind").subject(Long.toString(userId))
                .issuedAt(now.minusSeconds(120)).expiresAt(now.minusSeconds(1)).build();
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(
                new ImmutableSecret<>(new SecretKeySpec(SIGNING_KEY, "HmacSHA256")));
        return encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    private JsonNode register(String email, String password) throws Exception {
        String response = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registrationBody(email, password)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response);
    }

    private String registrationBody(String email, String password) throws Exception {
        return objectMapper.writeValueAsString(Map.of("displayName", "Alice", "email", email, "password", password));
    }

    private String loginBody(String email, String password) throws Exception {
        return objectMapper.writeValueAsString(Map.of("email", email, "password", password));
    }

    @TestConfiguration
    static class TestRoutes {
        @Bean
        ProtectedRoute protectedRoute() {
            return new ProtectedRoute();
        }
    }

    @TestComponent
    @RestController
    static class ProtectedRoute {
        @GetMapping("/test/protected")
        Map<String, Long> protectedResource(@AuthenticationPrincipal AuthenticatedUser principal) {
            return Map.of("userId", principal.id());
        }
    }
}
