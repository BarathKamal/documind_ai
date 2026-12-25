package com.documind.repository;

import com.documind.entity.Document;
import com.documind.entity.User;
import com.documind.enums.DocumentStatus;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PersistenceIT {

    @Autowired
    private UserRepository users;

    @Autowired
    private DocumentRepository documents;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void persistsUsersAndValidatesFlywayMigration() {
        User user = users.saveAndFlush(new User("  Owner@Example.test  ", "Owner", "test-hash"));
        entityManager.clear();

        User persisted = users.findByEmail(User.normalizeEmail("OWNER@EXAMPLE.TEST")).orElseThrow();
        assertThat(persisted.getId()).isPositive().isEqualTo(user.getId());
        assertThat(persisted.getEmail()).isEqualTo("owner@example.test");
        assertThat(persisted.getDisplayName()).isEqualTo("Owner");
        assertThat(persisted.getPasswordHash()).isEqualTo("test-hash");
        assertThat(persisted.getCreatedAt()).isNotNull();
        assertThat(persisted.getUpdatedAt()).isNotNull();
        assertThat(users.existsByEmail("owner@example.test")).isTrue();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '1' AND success = 1",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void rejectsDuplicateNormalizedEmail() {
        users.saveAndFlush(new User("owner@example.test", "Owner", "test-hash"));

        assertThatThrownBy(() -> users.saveAndFlush(new User(" OWNER@EXAMPLE.TEST ", "Duplicate", "test-hash")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void persistsDocumentMetadataAndIngestionState() {
        User owner = saveUser("owner@example.test");
        Document document = saveDocument(owner, "private-key");
        Long documentId = document.getId();
        entityManager.clear();

        Document persisted = documents.findByIdAndUser_Id(documentId, owner.getId()).orElseThrow();
        assertThat(persisted.getUser().getId()).isEqualTo(owner.getId());
        assertThat(persisted.getFilename()).isEqualTo("policy.txt");
        assertThat(persisted.getMimeType()).isEqualTo("text/plain");
        assertThat(persisted.getSizeBytes()).isEqualTo(20);
        assertThat(persisted.getStorageKey()).isEqualTo("private-key");
        assertThat(persisted.getStatus()).isEqualTo(DocumentStatus.PROCESSING);
        assertThat(persisted.getChunkCount()).isZero();
        assertThat(persisted.getFailureReason()).isNull();
        assertThat(persisted.isDeletionPending()).isFalse();
        Instant createdAt = persisted.getCreatedAt();
        Instant updatedAt = persisted.getUpdatedAt();
        assertThat(createdAt).isNotNull();
        assertThat(updatedAt).isNotNull();

        persisted.markFailed("No extractable text");
        documents.flush();
        entityManager.clear();
        persisted = documents.findByIdAndUser_Id(documentId, owner.getId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(DocumentStatus.FAILED);
        assertThat(persisted.getFailureReason()).isEqualTo("No extractable text");

        persisted.markReady(5);
        persisted.markDeletionPending();
        documents.flush();
        entityManager.clear();
        persisted = documents.findByIdAndUser_Id(documentId, owner.getId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(DocumentStatus.READY);
        assertThat(persisted.getChunkCount()).isEqualTo(5);
        assertThat(persisted.getFailureReason()).isNull();
        assertThat(persisted.isDeletionPending()).isTrue();
        assertThat(persisted.getCreatedAt()).isEqualTo(createdAt);
        assertThat(persisted.getUpdatedAt()).isAfterOrEqualTo(updatedAt);
    }

    @Test
    void scopesDocumentLookupsPaginationAndRetrievalToTheOwner() {
        User owner = saveUser("owner@example.test");
        User other = saveUser("other@example.test");
        Document ready = saveDocument(owner, "ready");
        ready.markReady(1);
        Document processing = saveDocument(owner, "processing");
        Document failed = saveDocument(owner, "failed");
        failed.markFailed("No text");
        Document pending = saveDocument(owner, "pending");
        pending.markReady(1);
        pending.markDeletionPending();
        Document otherReady = saveDocument(other, "other-ready");
        otherReady.markReady(2);
        documents.flush();
        entityManager.clear();

        // Force distinct dates and a tied timestamp to verify the complete sort order.
        jdbc.update("UPDATE documents SET created_at = '2026-01-01 00:00:00.000000' WHERE id = ?", ready.getId());
        jdbc.update("UPDATE documents SET created_at = '2026-01-02 00:00:00.000000' WHERE id IN (?, ?)",
                processing.getId(), failed.getId());
        jdbc.update("UPDATE documents SET created_at = '2026-01-03 00:00:00.000000' WHERE id = ?", pending.getId());

        assertThat(documents.findByIdAndUser_Id(ready.getId(), other.getId())).isEmpty();
        assertThat(documents.findByIdAndUser_Id(otherReady.getId(), owner.getId())).isEmpty();
        assertThat(documents.findByIdAndUser_Id(ready.getId(), owner.getId())).isPresent();

        var page = documents.findAllByUser_IdOrderByCreatedAtDescIdDesc(owner.getId(), PageRequest.of(0, 2));
        assertThat(page.getTotalElements()).isEqualTo(4);
        assertThat(page.getContent()).extracting(Document::getId).containsExactly(pending.getId(), failed.getId());
        assertThat(documents.findAllByUser_IdOrderByCreatedAtDescIdDesc(owner.getId(), PageRequest.of(1, 2))
                .getContent()).extracting(Document::getId).containsExactly(processing.getId(), ready.getId());
        assertThat(documents.findAllByUser_IdOrderByCreatedAtDescIdDesc(other.getId(), PageRequest.of(0, 20))
                .getContent()).extracting(Document::getId).containsExactly(otherReady.getId());

        assertThat(documents.findReadyDocumentIdsByUserId(owner.getId())).containsExactly(ready.getId());
        assertThat(documents.findReadyDocumentIdsByUserId(other.getId())).containsExactly(otherReady.getId());
    }

    @Test
    void rejectsDuplicateStorageKeysAcrossOwners() {
        User owner = saveUser("owner@example.test");
        User other = saveUser("other@example.test");
        saveDocument(owner, "unique-key");

        assertThatThrownBy(() -> saveDocument(other, "unique-key"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsInvalidDocumentFieldsAndMissingOwnerAtTheDatabase() {
        User owner = saveUser("owner@example.test");
        assertThatThrownBy(() -> insertDocument(owner.getId(), "bad-size", 0, "PROCESSING", 0))
                .isInstanceOf(DataAccessException.class).hasStackTraceContaining("chk_documents_size");
        assertThatThrownBy(() -> insertDocument(owner.getId(), "bad-status", 20, "INVALID", 0))
                .isInstanceOf(DataAccessException.class).hasStackTraceContaining("chk_documents_status");
        assertThatThrownBy(() -> insertDocument(owner.getId(), "bad-count", 20, "PROCESSING", -1))
                .isInstanceOf(DataAccessException.class).hasStackTraceContaining("chk_documents_chunk_count");
        assertThatThrownBy(() -> insertDocument(Long.MAX_VALUE, "missing-owner", 20, "PROCESSING", 0))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void preventsRemovingAUserWhoOwnsADocument() {
        User owner = saveUser("owner@example.test");
        saveDocument(owner, "owned");

        assertThatThrownBy(() -> jdbc.update("DELETE FROM users WHERE id = ?", owner.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private User saveUser(String email) {
        return users.saveAndFlush(new User(email, "Example", "test-hash"));
    }

    private Document saveDocument(User owner, String storageKey) {
        return documents.saveAndFlush(new Document(owner, "policy.txt", "text/plain", 20, storageKey));
    }

    private void insertDocument(long ownerId, String storageKey, long sizeBytes, String status, int chunkCount) {
        jdbc.update("""
                INSERT INTO documents
                    (user_id, filename, mime_type, size_bytes, storage_key, status, chunk_count, created_at, updated_at)
                VALUES (?, 'file.txt', 'text/plain', ?, ?, ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, ownerId, sizeBytes, storageKey, status, chunkCount);
    }
}
