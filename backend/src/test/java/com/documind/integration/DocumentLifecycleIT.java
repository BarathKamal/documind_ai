package com.documind.integration;

import com.documind.client.DocumentVectorGateway;
import com.documind.entity.Document;
import com.documind.entity.User;
import com.documind.enums.DocumentStatus;
import com.documind.exception.RagServiceException;
import com.documind.repository.DocumentRepository;
import com.documind.repository.UserRepository;
import com.documind.security.JwtService;
import com.documind.service.DocumentService;
import com.documind.service.FileStorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.Resource;
import org.springframework.core.task.TaskExecutor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class DocumentLifecycleIT {

    private static final Path STORAGE_DIRECTORY = temporaryStorage();

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper mapper;
    @Autowired private UserRepository users;
    @Autowired private DocumentRepository documents;
    @Autowired private JwtService jwt;
    @Autowired private FileStorageService storage;
    @Autowired private DocumentService service;

    @MockitoBean private DocumentVectorGateway gateway;
    @MockitoBean(name = "documentIngestionExecutor") private TaskExecutor executor;

    private User owner;
    private User other;
    private final List<Runnable> queued = new ArrayList<>();

    @DynamicPropertySource
    static void configuration(DynamicPropertyRegistry registry) {
        String secret = Base64.getEncoder().encodeToString(new SecureRandom().generateSeed(32));
        registry.add("documind.security.jwt.secret", () -> secret);
        registry.add("documind.storage.directory", STORAGE_DIRECTORY::toString);
    }

    @BeforeEach
    void setUp() {
        owner = users.saveAndFlush(new User("doc-" + UUID.randomUUID() + "@example.test", "Owner", "test-hash"));
        other = users.saveAndFlush(new User("doc-" + UUID.randomUUID() + "@example.test", "Other", "test-hash"));
        queued.clear();
        doAnswer(invocation -> {
            queued.add(invocation.getArgument(0));
            return null;
        }).when(executor).execute(any(Runnable.class));
    }

    @AfterEach
    void cleanUp() {
        for (User user : List.of(owner, other)) {
            var owned = documents.findAllByUser_IdOrderByCreatedAtDescIdDesc(user.getId(), PageRequest.of(0, 100));
            for (Document document : owned) {
                storage.delete(document.getStorageKey());
                documents.deleteById(document.getId());
            }
            users.deleteById(user.getId());
        }
    }

    @AfterAll
    static void removeTemporaryStorage() throws IOException {
        Files.deleteIfExists(STORAGE_DIRECTORY);
    }

    @Test
    void uploadsListsAndIndexesOnlyForAuthenticatedOwner() throws Exception {
        long id = upload(owner);
        Document persisted = documents.findById(id).orElseThrow();
        assertThat(persisted.getUser().getId()).isEqualTo(owner.getId());
        assertThat(persisted.getStatus()).isEqualTo(DocumentStatus.PROCESSING);
        assertThat(queued).hasSize(1);

        when(gateway.ingest(eq(owner.getId()), eq(id), eq("policy.txt"), any(Resource.class)))
                .thenAnswer(invocation -> {
                    Resource original = invocation.getArgument(3);
                    try (var input = original.getInputStream()) {
                        assertThat(new String(input.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("Annual leave: 24 days.");
                    }
                    return 3;
                });
        queued.remove(0).run();
        mvc.perform(get("/api/documents").header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].status").value("READY"))
                .andExpect(jsonPath("$.items[0].chunkCount").value(3))
                .andExpect(jsonPath("$.items[0].storageKey").doesNotExist());
        mvc.perform(get("/api/documents").header(HttpHeaders.AUTHORIZATION, token(other)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        assertThat(documents.findReadyDocumentIdsByUserId(owner.getId())).contains(id);
    }

    @Test
    void rejectsUnauthorizedInvalidAndOversizedUploads() throws Exception {
        mvc.perform(multipart("/api/documents").file(textFile()))
                .andExpect(status().isUnauthorized());
        mvc.perform(multipart("/api/documents").header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_FILE"));
        mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file", "bad.pdf", "application/pdf",
                        "bad".getBytes(StandardCharsets.UTF_8))).header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_FILE"));
        mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file", "file.exe", "application/octet-stream",
                        new byte[]{1})).header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.requestId").isNotEmpty());
        mvc.perform(multipart("/api/documents").file(new MockMultipartFile("file", "big.pdf", "application/pdf",
                        new byte[(int) Document.MAX_SIZE_BYTES + 1])).header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
        assertThat(queued).isEmpty();
    }

    @Test
    void rejectsInvalidPaginationAndListsPages() throws Exception {
        upload(owner);
        upload(owner);
        mvc.perform(get("/api/documents").param("size", "1").header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalElements").value(2)).andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get("/api/documents").param("page", "-1").header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(get("/api/documents").param("size", "101").header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void returnsNotFoundForOtherOwnersAndConflictWhileProcessing() throws Exception {
        long id = upload(owner);
        mvc.perform(delete("/api/documents/{id}", id).header(HttpHeaders.AUTHORIZATION, token(other)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        mvc.perform(delete("/api/documents/{id}", id).header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DOCUMENT_PROCESSING"));
        mvc.perform(delete("/api/documents/0").header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isBadRequest());
        verify(gateway, never()).delete(anyLong(), anyLong());
    }

    @Test
    void ingestionFailureProducesSafeFailedStatus() throws Exception {
        long id = upload(owner);
        when(gateway.ingest(anyLong(), anyLong(), anyString(), any(Resource.class)))
                .thenThrow(new RagServiceException(RagServiceException.Failure.TIMEOUT));
        queued.remove(0).run();
        mvc.perform(get("/api/documents").header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].status").value("FAILED"))
                .andExpect(jsonPath("$.items[0].failureReason").value("Document indexing failed."));
        assertThat(documents.findReadyDocumentIdsByUserId(owner.getId())).isEmpty();
        assertThat(documents.findById(id)).isPresent();
    }

    @Test
    void unavailableIngestionProducesSafeFailedStatus() throws Exception {
        long id = upload(owner);
        when(gateway.ingest(anyLong(), anyLong(), anyString(), any(Resource.class)))
                .thenThrow(new RagServiceException(RagServiceException.Failure.UNAVAILABLE));
        queued.remove(0).run();
        mvc.perform(get("/api/documents").header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].status").value("FAILED"))
                .andExpect(jsonPath("$.items[0].failureReason").value("The document indexing service is unavailable."));
        assertThat(documents.findReadyDocumentIdsByUserId(owner.getId())).isEmpty();
        assertThat(documents.findById(id)).isPresent();
    }

    @Test
    void deletionFailurePersistsPendingAndRetryRemovesStorageAndMetadata() throws Exception {
        long id = upload(owner);
        when(gateway.ingest(anyLong(), anyLong(), anyString(), any(Resource.class))).thenReturn(1);
        queued.remove(0).run();
        String key = documents.findById(id).orElseThrow().getStorageKey();
        doThrow(new RagServiceException(RagServiceException.Failure.UNAVAILABLE)).doNothing()
                .when(gateway).delete(owner.getId(), id);

        mvc.perform(delete("/api/documents/{id}", id).header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("RAG_UNAVAILABLE"));
        assertThat(documents.findById(id).orElseThrow().isDeletionPending()).isTrue();
        assertThat(documents.findReadyDocumentIdsByUserId(owner.getId())).isEmpty();
        assertThat(storage.load(key).exists()).isTrue();
        mvc.perform(delete("/api/documents/{id}", id).header(HttpHeaders.AUTHORIZATION, token(owner)))
                .andExpect(status().isNoContent());
        assertThat(documents.findById(id)).isEmpty();
        assertThat(Files.exists(STORAGE_DIRECTORY.resolve(key))).isFalse();
        verify(gateway, times(2)).delete(owner.getId(), id);
    }

    @Test
    void recoversPersistedProcessingMetadata() {
        String key = storage.store(textFile());
        Document document = documents.saveAndFlush(new Document(owner, "policy.txt", "text/plain", 22, key));
        when(gateway.ingest(anyLong(), anyLong(), anyString(), any(Resource.class))).thenReturn(2);

        service.recoverProcessingDocuments();
        assertThat(queued).hasSize(1);
        queued.remove(0).run();
        assertThat(documents.findById(document.getId()).orElseThrow().getStatus()).isEqualTo(DocumentStatus.READY);
    }

    private long upload(User user) throws Exception {
        String body = mvc.perform(multipart("/api/documents").file(textFile())
                        .param("userId", other.getId().toString()).header(HttpHeaders.AUTHORIZATION, token(user)))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.chunkCount").value(0))
                .andExpect(jsonPath("$.filename").value("policy.txt"))
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(body).path("id").asLong();
    }

    private MockMultipartFile textFile() {
        return new MockMultipartFile("file", "policy.txt", "text/plain",
                "Annual leave: 24 days.".getBytes(StandardCharsets.UTF_8));
    }

    private String token(User user) {
        return "Bearer " + jwt.issueToken(user.getId());
    }

    private static Path temporaryStorage() {
        try {
            return Files.createTempDirectory("documind-document-it-");
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to create test storage", exception);
        }
    }
}
