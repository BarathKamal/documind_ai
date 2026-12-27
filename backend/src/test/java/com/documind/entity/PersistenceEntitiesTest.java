/*
 * Verifies entity invariants and serialization behavior for persisted users,
 * documents, conversations, messages, and source citations.
 */
package com.documind.entity;

import com.documind.enums.DocumentStatus;
import com.documind.enums.MessageRole;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class PersistenceEntitiesTest {

    // Ensures user email normalization and password hash privacy remain intact.
    @Test
    void normalizesEmailAndDoesNotSerializePasswordHash() throws Exception {
        User user = new User("  Example@EXAMPLE.test  ", "Example", "test-hash");

        assertThat(user.getEmail()).isEqualTo("example@example.test");
        assertThat(user.getPasswordHash()).isEqualTo("test-hash");
        assertThat(new ObjectMapper().writeValueAsString(user))
                .doesNotContain("passwordHash", "test-hash");
    }

    // Verifies document ingestion states and deletion markers can be updated safely.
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

    // Checks document size and chunk-count bounds at the entity boundary.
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

    // Verifies user and assistant message outcomes are represented with the right nullability.
    @Test
    void createsConversationMessagesWithRoleSpecificOutcomes() {
        User user = new User("owner@example.test", "Owner", "test-hash");
        Conversation conversation = new Conversation(user, "Annual leave");
        ChatMessage question = new ChatMessage(conversation, MessageRole.USER, "How much leave?", null, null, null);
        ChatMessage answer = new ChatMessage(conversation, MessageRole.ASSISTANT, "24 days.", true, false, null);

        assertThat(conversation.getUser()).isSameAs(user);
        assertThat(conversation.getTitle()).isEqualTo("Annual leave");
        assertThat(question.getRole()).isEqualTo(MessageRole.USER);
        assertThat(question.getGrounded()).isNull();
        assertThat(answer.getRole()).isEqualTo(MessageRole.ASSISTANT);
        assertThat(answer.getGrounded()).isTrue();
        assertThat(answer.getBlocked()).isFalse();
    }

    // Rejects assistant messages without required outcome flags and user messages with assistant metadata.
    @Test
    void rejectsInvalidMessageOutcomeCombinations() {
        Conversation conversation = new Conversation(new User("owner@example.test", "Owner", "test-hash"), "Question");

        assertThatIllegalArgumentException().isThrownBy(() ->
                new ChatMessage(conversation, MessageRole.ASSISTANT, "Answer", null, false, null));
        assertThatIllegalArgumentException().isThrownBy(() ->
                new ChatMessage(conversation, MessageRole.USER, "Question", true, false, null));
    }

    // Verifies citation snapshots preserve source metadata and enforce one-based page numbers.
    @Test
    void retainsCitationSnapshotFieldsAndValidatesPage() {
        User user = new User("owner@example.test", "Owner", "test-hash");
        Document document = new Document(user, "policy.pdf", "application/pdf", 10, "key");
        Conversation conversation = new Conversation(user, "Question");
        ChatMessage answer = new ChatMessage(conversation, MessageRole.ASSISTANT, "Answer", true, false, null);
        SourceCitation citation = new SourceCitation(answer, document, "policy.pdf", 1, "chunk-1", 0.9);

        assertThat(citation.getDocument()).isSameAs(document);
        assertThat(citation.getDocumentName()).isEqualTo("policy.pdf");
        assertThat(citation.getPage()).isEqualTo(1);
        assertThat(citation.getChunkId()).isEqualTo("chunk-1");
        assertThat(citation.getScore()).isEqualTo(0.9);
        assertThatIllegalArgumentException().isThrownBy(
                () -> new SourceCitation(answer, document, "policy.pdf", 0, "chunk-2", null));

        ChatMessage question = new ChatMessage(conversation, MessageRole.USER, "Question", null, null, null);
        assertThatIllegalArgumentException().isThrownBy(
                () -> new SourceCitation(question, document, "policy.pdf", null, "chunk-3", null));
    }

    // Ensures entity objects do not expose password data when serialized as JSON.
    @Test
    void doesNotSerializeSensitiveUserFieldsThroughRelatedChatEntities() throws Exception {
        User user = new User("owner@example.test", "Owner", "secret-hash");
        Conversation conversation = new Conversation(user, "Question");
        String json = new ObjectMapper().writeValueAsString(conversation);

        assertThat(json).doesNotContain("passwordHash", "secret-hash");
    }
}
