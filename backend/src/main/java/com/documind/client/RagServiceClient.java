/*
 * Calls the internal FastAPI query and health endpoints using service-token
 * authentication and bounded request timeouts.
 */
package com.documind.client;

import com.documind.config.RagServiceProperties;
import com.documind.dto.request.RagQueryRequest;
import com.documind.dto.response.RagHealthResponse;
import com.documind.dto.response.RagQueryResponse;
import com.documind.exception.RagServiceException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestClientException;

@Component
public class RagServiceClient {
    private final RestClient client;
    private final RestClient healthClient;
    private final RagServiceProperties properties;

    // Builds a client facade from the shared HTTP client and validated service settings.
    public RagServiceClient(@Qualifier("ragRestClient") RestClient ragRestClient,
                            @Qualifier("ragHealthRestClient") RestClient healthClient,
                            RagServiceProperties properties) {
        this.client = ragRestClient;
        this.healthClient = healthClient;
        this.properties = properties;
    }

    // Sends a scoped query and maps only structured RAG response data.
    public RagQueryResponse query(RagQueryRequest request) {
        try {
            RagQueryResponse response = client.post().uri("/query")
                    .header("X-Service-Token", properties.serviceToken())
                    .body(request).retrieve().body(RagQueryResponse.class);
            if (!validQueryResponse(response, request)) {
                throw new RagServiceException(RagServiceException.Failure.INVALID_RESPONSE);
            }
            return response;
        } catch (RestClientResponseException exception) {
            throw RagHttpErrors.fromResponse(exception.getStatusCode());
        } catch (ResourceAccessException exception) {
            throw RagHttpErrors.fromTransport(exception);
        } catch (RestClientException exception) {
            throw new RagServiceException(RagServiceException.Failure.INVALID_RESPONSE);
        }
    }

    // Checks RAG readiness using the internal service token and short health timeout.
    public RagHealthResponse health() {
        try {
            RagHealthResponse response = healthClient.get().uri("/health")
                    .header("X-Service-Token", properties.serviceToken())
                    .retrieve().body(RagHealthResponse.class);
            if (response == null || response.status() == null) {
                throw new RagServiceException(RagServiceException.Failure.INVALID_RESPONSE);
            }
            return response;
        } catch (RestClientResponseException exception) {
            throw RagHttpErrors.fromResponse(exception.getStatusCode());
        } catch (ResourceAccessException exception) {
            throw RagHttpErrors.fromTransport(exception);
        } catch (RestClientException exception) {
            throw new RagServiceException(RagServiceException.Failure.INVALID_RESPONSE);
        }
    }

    // Recheck citations against the trusted request scope before public persistence.
    private boolean validQueryResponse(RagQueryResponse response, RagQueryRequest request) {
        if (response == null || response.answer() == null || response.answer().isBlank()) return false;
        if (!response.grounded()) {
            if (!response.sources().isEmpty()) return false;
            return response.blocked() ? "prompt_injection".equals(response.reason())
                    : "no_relevant_context".equals(response.reason()) || "output_validation_failed".equals(response.reason());
        }
        if (response.blocked() || response.reason() != null || response.sources().isEmpty()) return false;
        return response.sources().stream().allMatch(source ->
                source.documentId() != null && request.allowedDocumentIds().contains(source.documentId())
                && (request.documentId() == null || request.documentId().equals(source.documentId()))
                && source.document() != null && !source.document().isBlank()
                && source.chunkId() != null
                && source.chunkId().startsWith("u" + request.userId() + "-d" + source.documentId() + "-c")
                && (source.page() == null || source.page() > 0)
                && (source.score() == null || Double.isFinite(source.score())
                    && source.score() >= 0 && source.score() <= 1));
    }
}
