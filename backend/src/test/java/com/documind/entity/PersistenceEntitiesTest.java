package com.documind.entity;

import com.documind.enums.DocumentStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class PersistenceEntitiesTest {

    @Test
    void normalizesEmailAndDoesNotSerializePasswordHash() throws Exception {
        User user = new User("  Example@EXAMPLE.test  ", "Example", "test-hash");

        assertThat(user.getEmail()).isEqualTo("example@example.test");
        assertThat(user.getPasswordHash()).isEqualTo("test-hash");
        assertThat(new ObjectMapper().writeValueAsString(user))
                .doesNotContain("passwordHash", "test-hash");
    }

    @Test
    void recordsIngestionStateAndDeletionMarker() {
        User user = new User("owner@example.test", "Owner", "test-hash");
        Document document = new Document(user, "file.txt", "text/plain", 20, "file-key");

        assertThat(document.getStatus()).isEqualTo(DocumentStatus.PROCESSING);
        assertThat(document.getChunkCount()).isZero();
        assertThat(document.isDeletionPending()).isFalse();
        assertThat(document.getFailureReason()).isNull();

        document.markFailed("No extractable text");
        assertThat(document.getStatus()).isEqualTo(DocumentStatus.FAILED);
        assertThat(document.getFailureReason()).isEqualTo("No extractable text");

        document.markReady(3);
        assertThat(document.getStatus()).isEqualTo(DocumentStatus.READY);
        assertThat(document.getChunkCount()).isEqualTo(3);
        assertThat(document.getFailureReason()).isNull();

        document.markDeletionPending();
        assertThat(document.isDeletionPending()).isTrue();
        assertThat(document.getStatus()).isEqualTo(DocumentStatus.READY);
    }

    @Test
    void enforcesDocumentSizeAndChunkCountBounds() {
        User user = new User("owner@example.test", "Owner", "test-hash");
        Document document = new Document(user, "file.txt", "text/plain", Document.MAX_SIZE_BYTES, "file-key");

        assertThat(document.getSizeBytes()).isEqualTo(Document.MAX_SIZE_BYTES);
        assertThatIllegalArgumentException().isThrownBy(
                () -> new Document(user, "empty.txt", "text/plain", 0, "empty"));
        assertThatIllegalArgumentException().isThrownBy(
                () -> new Document(user, "large.txt", "text/plain", Document.MAX_SIZE_BYTES + 1, "large"));
        assertThatIllegalArgumentException().isThrownBy(() -> document.markReady(-1));
        assertThat(document.getStatus()).isEqualTo(DocumentStatus.PROCESSING);
    }
}
