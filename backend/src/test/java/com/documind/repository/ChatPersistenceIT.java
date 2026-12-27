/*
 * Verifies chat persistence mappings, Flyway constraints, ordering, ownership
 * isolation, and citation retention against the configured MySQL database.
 */
package com.documind.repository;

import com.documind.entity.ChatMessage;
import com.documind.entity.Conversation;
import com.documind.entity.Document;
import com.documind.entity.SourceCitation;
import com.documind.entity.User;
import com.documind.enums.MessageRole;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ChatPersistenceIT {
    @Autowired private UserRepository users;
    @Autowired private DocumentRepository documents;
    @Autowired private ConversationRepository conversations;
    @Autowired private ChatMessageRepository messages;
    @Autowired private SourceCitationRepository citations;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbc;

    // Persists chat records, verifies ownership queries, and retains citation snapshots after document deletion.
    @Test
    void persistsOwnedConversationMessagesAndCitationSnapshots() {
        User owner = saveUser("chat-owner@example.test");
        User other = saveUser("chat-other@example.test");
        Document document = documents.saveAndFlush(new Document(owner, "policy.pdf", "application/pdf", 200, "chat-doc"));
        Conversation conversation = conversations.saveAndFlush(new Conversation(owner, "Annual leave policy"));
        ChatMessage question = messages.saveAndFlush(
                new ChatMessage(conversation, MessageRole.USER, "How much leave?", null, null, null));
        ChatMessage answer = messages.saveAndFlush(
                new ChatMessage(conversation, MessageRole.ASSISTANT, "24 days.", true, false, null));
        SourceCitation citation = citations.saveAndFlush(
                new SourceCitation(answer, document, "policy.pdf", 1, "u1-d1-c0", 0.91));
        entityManager.clear();

        assertThat(conversations.findByIdAndUser_Id(conversation.getId(), owner.getId())).isPresent();
        assertThat(conversations.findByIdAndUser_Id(conversation.getId(), other.getId())).isEmpty();
        assertThat(messages.findAllByConversation_IdAndConversation_User_IdOrderByCreatedAtAscIdAsc(
                conversation.getId(), owner.getId(), PageRequest.of(0, 10)))
                .extracting(ChatMessage::getRole).containsExactly(MessageRole.USER, MessageRole.ASSISTANT);
        assertThat(messages.findAllByConversation_IdAndConversation_User_IdOrderByCreatedAtAscIdAsc(
                conversation.getId(), other.getId(), PageRequest.of(0, 10))).isEmpty();
        assertThat(citations.findAllByMessage_IdOrderByIdAsc(answer.getId())).hasSize(1);

        jdbc.update("DELETE FROM documents WHERE id = ?", document.getId());
        entityManager.clear();
        SourceCitation retained = citations.findById(citation.getId()).orElseThrow();
        assertThat(retained.getDocument()).isNull();
        assertThat(retained.getDocumentName()).isEqualTo("policy.pdf");
        assertThat(retained.getPage()).isEqualTo(1);
        assertThat(retained.getChunkId()).isEqualTo("u1-d1-c0");
    }

    // Enforces unique citation chunks and allowed message roles through database constraints.
    @Test
    void rejectsDuplicateCitationChunksAndInvalidMessageRoles() {
        User owner = saveUser("constraint-owner@example.test");
        Conversation conversation = conversations.saveAndFlush(new Conversation(owner, "Question"));
        ChatMessage answer = messages.saveAndFlush(
                new ChatMessage(conversation, MessageRole.ASSISTANT, "Answer", true, false, null));
        citations.saveAndFlush(new SourceCitation(answer, null, "source.txt", null, "chunk-1", null));

        assertThatThrownBy(() -> citations.saveAndFlush(
                new SourceCitation(answer, null, "source.txt", null, "chunk-1", null)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO chat_messages (conversation_id, role, content, created_at)
                VALUES (?, 'SYSTEM', 'invalid role', UTC_TIMESTAMP(6))
                """, conversation.getId())).isInstanceOf(DataIntegrityViolationException.class);
    }

    // Saves a unique test owner with a valid minimal account record.
    private User saveUser(String email) {
        return users.saveAndFlush(new User(email, "Test User", "test-hash"));
    }
}
