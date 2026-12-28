/*
 * Implements DocumentVectorGateway using the real internal FastAPI endpoints.
 * Sends original document bytes and trusted owner/document metadata over authenticated
 * HTTP, checks the indexing acknowledgement, and deletes vectors by the exact scope.
 */
package com.documind.client;

import com.documind.config.RagServiceProperties;
import com.documind.dto.response.RagIngestionResponse;
import com.documind.exception.RagServiceException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.Objects;

@Component
public class FastApiDocumentVectorGateway implements DocumentVectorGateway {
    private final RestClient ingestionClient;
    private final RestClient documentClient;
    private final RagServiceProperties properties;

    // Use a longer timeout for indexing and the existing shorter client for vector deletion.
    public FastApiDocumentVectorGateway(@Qualifier("ragIngestionRestClient") RestClient ingestionClient,
                                       @Qualifier("ragRestClient") RestClient documentClient,
                                       RagServiceProperties properties) {
        this.ingestionClient = ingestionClient;
        this.documentClient = documentClient;
        this.properties = properties;
    }

    @Override
    public int ingest(long userId, long documentId, String filename, Resource file) {
        // Use the validated display filename instead of the private UUID storage filename.
        MultiValueMap<String, Object> multipart = new LinkedMultiValueMap<>();
        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentDisposition(ContentDisposition.formData().name("file").filename(filename).build());
        fileHeaders.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        multipart.add("file", new HttpEntity<>(file, fileHeaders));
        multipart.add("userId", Long.toString(userId));
        multipart.add("documentId", Long.toString(documentId));
        multipart.add("filename", filename);

        try {
            // Spring's multipart converter streams the original file and constructs the wire request.
            ResponseEntity<RagIngestionResponse> result = ingestionClient.post().uri("/ingest")
                    .header("X-Service-Token", properties.serviceToken())
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(multipart).retrieve().toEntity(RagIngestionResponse.class);

            // Only accept an explicit READY acknowledgement for the same trusted document scope.
            RagIngestionResponse response = result.getBody();
            if (result.getStatusCode() != HttpStatus.OK || response == null
                    || !Objects.equals(response.userId(), userId)
                    || !Objects.equals(response.documentId(), documentId)
                    || !"READY".equals(response.status())
                    || response.chunkCount() == null || response.chunkCount() < 1) {
                throw new RagServiceException(RagServiceException.Failure.INVALID_RESPONSE);
            }
            return response.chunkCount();
        } catch (RestClientResponseException exception) {
            throw RagHttpErrors.fromResponse(exception.getStatusCode());
        } catch (ResourceAccessException exception) {
            throw RagHttpErrors.fromTransport(exception);
        } catch (RestClientException exception) {
            // A malformed success body cannot be used as indexing confirmation.
            throw new RagServiceException(RagServiceException.Failure.INVALID_RESPONSE);
        }
    }

    @Override
    public void delete(long userId, long documentId) {
        try {
            // Include the owner as a query parameter; never delete vectors by document ID alone.
            ResponseEntity<Void> result = documentClient.delete()
                    .uri(builder -> builder.path("/documents/{id}").queryParam("userId", userId).build(documentId))
                    .header("X-Service-Token", properties.serviceToken())
                    .retrieve().toBodilessEntity();
            // The internal contract returns 204 only after scoped deletion finishes.
            if (result.getStatusCode() != HttpStatus.NO_CONTENT) {
                throw new RagServiceException(RagServiceException.Failure.INVALID_RESPONSE);
            }
        } catch (RestClientResponseException exception) {
            throw RagHttpErrors.fromResponse(exception.getStatusCode());
        } catch (ResourceAccessException exception) {
            throw RagHttpErrors.fromTransport(exception);
        } catch (RestClientException exception) {
            throw new RagServiceException(RagServiceException.Failure.INVALID_RESPONSE);
        }
    }
}
