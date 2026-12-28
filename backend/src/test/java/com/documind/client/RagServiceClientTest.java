/*
 * Verifies RAG client request authentication, DTO mapping, and safe upstream
 * failure classification without requiring a running FastAPI service.
 */
package com.documind.client;

import com.documind.config.RagServiceProperties;
import com.documind.dto.request.RagQueryRequest;
import com.documind.exception.RagServiceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class RagServiceClientTest {
    private MockRestServiceServer server;
    private RagServiceClient client;

    // Creates an isolated mock HTTP server and client for each test case.
    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://rag.test:8000");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new RagServiceClient(builder.build(), builder.build(), new RagServiceProperties(
                "http://rag.test:8000", "internal-test-token", Duration.ofSeconds(1),
                Duration.ofSeconds(30), Duration.ofSeconds(2), Duration.ofSeconds(180)));
    }

    // Sends the agreed trusted scope and maps grounded citation data from the RAG response.
    @Test
    void sendsAuthenticatedQueryAndMapsResponse() {
        server.expect(requestTo("http://rag.test:8000/query"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Service-Token", "internal-test-token"))
                .andExpect(content().json("""
                        {"userId":101,"allowedDocumentIds":[25],"documentId":25,
                         "question":"How much leave?","chatHistory":[{"role":"USER","content":"Hello"}]}
                        """))
                .andRespond(withSuccess("""
                        {"answer":"24 days.","sources":[{"documentId":25,"document":"policy.pdf",
                         "page":1,"chunkId":"u101-d25-c0","score":0.91}],
                         "grounded":true,"blocked":false,"reason":null}
                        """, MediaType.APPLICATION_JSON));

        var result = client.query(new RagQueryRequest(101, List.of(25L), 25L, "How much leave?",
                List.of(new RagQueryRequest.ChatHistoryItem("USER", "Hello"))));

        assertThat(result.answer()).isEqualTo("24 days.");
        assertThat(result.grounded()).isTrue();
        assertThat(result.sources()).singleElement().satisfies(source -> {
            assertThat(source.chunkId()).isEqualTo("u101-d25-c0");
            assertThat(source.document()).isEqualTo("policy.pdf");
        });
        server.verify();
    }

    // Sends internal authentication and maps the health endpoint response.
    @Test
    void callsHealthEndpoint() {
        server.expect(requestTo("http://rag.test:8000/health"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Service-Token", "internal-test-token"))
                .andRespond(withSuccess("""
                        {"status":"UP","vectorStore":"UP","embeddingModel":"READY"}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.health().status()).isEqualTo("UP");
        server.verify();
    }

    // Classifies gateway timeout responses without retaining upstream response text.
    @Test
    void classifiesGatewayTimeout() {
        server.expect(requestTo("http://rag.test:8000/health"))
                .andRespond(withStatus(HttpStatus.GATEWAY_TIMEOUT).body("sensitive upstream detail"));

        assertThatThrownBy(client::health)
                .isInstanceOfSatisfying(RagServiceException.class, exception -> {
                    assertThat(exception.getFailure()).isEqualTo(RagServiceException.Failure.TIMEOUT);
                    assertThat(exception.getMessage()).doesNotContain("sensitive upstream detail");
                });
        server.verify();
    }

    // Classifies other upstream failures as unavailable without leaking response content.
    @Test
    void classifiesUpstreamFailureAsUnavailable() {
        server.expect(requestTo("http://rag.test:8000/health"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE).body("internal hostname"));

        assertThatThrownBy(client::health)
                .isInstanceOfSatisfying(RagServiceException.class, exception -> {
                    assertThat(exception.getFailure()).isEqualTo(RagServiceException.Failure.UNAVAILABLE);
                    assertThat(exception.getMessage()).doesNotContain("internal hostname");
                });
        server.verify();
    }

    @Test
    void rejectsCrossScopeCitationsAndMalformedJson() {
        server.expect(requestTo("http://rag.test:8000/query")).andRespond(withSuccess("""
                {"answer":"Unauthorized data","sources":[{"documentId":26,"document":"private.txt","chunkId":"u101-d26-c0001"}],
                 "grounded":true,"blocked":false}
                """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://rag.test:8000/query")).andRespond(withSuccess("bad json", MediaType.APPLICATION_JSON));
        var request = new RagQueryRequest(101, List.of(25L), 25L, "question", List.of());
        for (int attempt = 0; attempt < 2; attempt++) {
            assertThatThrownBy(() -> client.query(request))
                    .isInstanceOfSatisfying(RagServiceException.class,
                            failure -> assertThat(failure.getFailure()).isEqualTo(RagServiceException.Failure.INVALID_RESPONSE));
        }
        server.verify();
    }

    // Rejects an empty or malformed success body as an invalid upstream response.
    @Test
    void rejectsMissingQueryAnswer() {
        server.expect(requestTo("http://rag.test:8000/query"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.query(new RagQueryRequest(101, List.of(), null, "question", List.of())))
                .isInstanceOfSatisfying(RagServiceException.class,
                        exception -> assertThat(exception.getFailure())
                                .isEqualTo(RagServiceException.Failure.INVALID_RESPONSE));
        server.verify();
    }
}
