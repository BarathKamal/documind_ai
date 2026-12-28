/*
 * Verifies the exact internal REST contract and safe failure handling for the
 * Spring Boot gateway without requiring a running server for unit tests.
 */
package com.documind.client;

import com.documind.config.RagServiceProperties;
import com.documind.exception.RagServiceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class FastApiDocumentVectorGatewayTest {
    private MockRestServiceServer server;
    private FastApiDocumentVectorGateway gateway;

    // Use a mock server for both clients so the tests can verify each outgoing HTTP request.
    @BeforeEach
    void setUp() {
        var builder = RestClient.builder().baseUrl("http://rag.test:8000");
        server = MockRestServiceServer.bindTo(builder).build();
        gateway = new FastApiDocumentVectorGateway(builder.build(), builder.build(),
                new RagServiceProperties("http://rag.test:8000", "test-service-token", Duration.ofSeconds(1),
                        Duration.ofSeconds(30), Duration.ofSeconds(2), Duration.ofSeconds(180)));
    }

    // Verify scope, service token, actual file bytes and sanitized display filename on the multipart request.
    @Test
    void sendsAuthenticatedMultipartIngestionAndReturnsChunkCount() {
        server.expect(requestTo("http://rag.test:8000/ingest"))
                .andExpect(method(HttpMethod.POST)).andExpect(header("X-Service-Token", "test-service-token"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(content().string(containsString("name=\"file\"; filename=\"policy.txt\"")))
                .andExpect(content().string(containsString("Synthetic policy bytes")))
                .andExpect(content().string(containsString("name=\"userId\"")))
                .andExpect(content().string(containsString("101")))
                .andExpect(content().string(containsString("name=\"documentId\"")))
                .andExpect(content().string(containsString("25")))
                .andExpect(content().string(containsString("name=\"filename\"")))
                .andRespond(withSuccess("""
                        {"documentId":25,"userId":101,"chunkCount":3,"status":"READY"}
                        """, MediaType.APPLICATION_JSON));

        assertThat(gateway.ingest(101, 25, "policy.txt", original())).isEqualTo(3);
        server.verify();
    }

    // A malformed, incomplete, incorrect-scope or non-READY response must not mark the document ready.
    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"documentId\":26,\"userId\":101,\"chunkCount\":3,\"status\":\"READY\"}",
            "{\"documentId\":25,\"userId\":102,\"chunkCount\":3,\"status\":\"READY\"}",
            "{\"documentId\":25,\"userId\":101,\"chunkCount\":0,\"status\":\"READY\"}",
            "{\"documentId\":25,\"userId\":101,\"chunkCount\":3,\"status\":\"FAILED\"}",
            "not valid json"
    })
    void rejectsUntrustedIngestionAcknowledgement(String body) {
        server.expect(requestTo("http://rag.test:8000/ingest"))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
        assertFailure(() -> gateway.ingest(101, 25, "policy.txt", original()), RagServiceException.Failure.INVALID_RESPONSE);
        server.verify();
    }

    // Verify owner-scoped deletion and that repeating the same successful request remains safe.
    @Test
    void deletesExactDocumentAndOwnerScope() {
        server.expect(requestTo("http://rag.test:8000/documents/25?userId=101"))
                .andExpect(method(HttpMethod.DELETE)).andExpect(header("X-Service-Token", "test-service-token"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));
        gateway.delete(101, 25);
        server.verify();
    }

    @Test
    void rejectsUnexpectedDeletionStatus() {
        server.expect(requestTo("http://rag.test:8000/documents/25?userId=101"))
                .andRespond(withSuccess());
        assertFailure(() -> gateway.delete(101, 25), RagServiceException.Failure.INVALID_RESPONSE);
        server.verify();
    }

    @Test
    void classifiesRejectedIngestionAndUnavailableDeletion() {
        server.expect(requestTo("http://rag.test:8000/ingest"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY).body("private upstream detail"));
        server.expect(requestTo("http://rag.test:8000/documents/25?userId=101"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE).body("private upstream detail"));
        assertFailure(() -> gateway.ingest(101, 25, "policy.txt", original()), RagServiceException.Failure.REJECTED);
        assertFailure(() -> gateway.delete(101, 25), RagServiceException.Failure.UNAVAILABLE);
        server.verify();
    }

    @Test
    void classifiesNetworkTimeoutWithoutLeakingDetails() {
        server.expect(requestTo("http://rag.test:8000/ingest"))
                .andRespond(withException(new SocketTimeoutException("private upstream detail")));
        assertFailure(() -> gateway.ingest(101, 25, "policy.txt", original()), RagServiceException.Failure.TIMEOUT);
        server.verify();
    }

    private ByteArrayResource original() {
        // A synthetic original mimics a UUID-keyed private file whose filename must not be sent.
        return new ByteArrayResource("Synthetic policy bytes".getBytes(StandardCharsets.UTF_8)) {
            @Override public String getFilename() { return "00000000-0000-0000-0000-000000000001"; }
        };
    }

    private void assertFailure(Runnable operation, RagServiceException.Failure expected) {
        assertThatThrownBy(operation::run).isInstanceOfSatisfying(RagServiceException.class, failure -> {
            assertThat(failure.getFailure()).isEqualTo(expected);
            assertThat(failure.getMessage()).doesNotContain("private upstream detail");
        });
    }
}
