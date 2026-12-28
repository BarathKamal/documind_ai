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
import org.springframework.http.HttpStatusCode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.SocketTimeoutException;
import java.util.concurrent.TimeoutException;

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
            if (response == null || response.answer() == null) {
                throw new RagServiceException(RagServiceException.Failure.INVALID_RESPONSE);
            }
            return response;
        } catch (RestClientResponseException exception) {
            throw mapResponseFailure(exception.getStatusCode());
        } catch (ResourceAccessException exception) {
            throw mapTransportFailure(exception);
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
            throw mapResponseFailure(exception.getStatusCode());
        } catch (ResourceAccessException exception) {
            throw mapTransportFailure(exception);
        }
    }

    // Maps upstream status categories without exposing response bodies or credentials.
    private RagServiceException mapResponseFailure(HttpStatusCode status) {
        if (status.value() == 504) return new RagServiceException(RagServiceException.Failure.TIMEOUT);
        if (status.is4xxClientError()) return new RagServiceException(RagServiceException.Failure.REJECTED);
        return new RagServiceException(RagServiceException.Failure.UNAVAILABLE);
    }

    // Maps network timeouts separately from other service connectivity failures.
    private RagServiceException mapTransportFailure(ResourceAccessException exception) {
        Throwable cause = exception.getMostSpecificCause();
        if (cause instanceof SocketTimeoutException || cause instanceof TimeoutException) {
            return new RagServiceException(RagServiceException.Failure.TIMEOUT);
        }
        return new RagServiceException(RagServiceException.Failure.UNAVAILABLE);
    }
}
