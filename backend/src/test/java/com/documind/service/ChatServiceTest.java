/*
 * Verifies authenticated chat orchestration, owner-scoped resource checks,
 * RAG context construction, and conversation history behavior.
 */
package com.documind.service;

import com.documind.client.RagServiceClient;
import com.documind.dto.request.ChatRequest;
import com.documind.dto.request.RagQueryRequest;
import com.documind.dto.response.RagQueryResponse;
import com.documind.entity.Conversation;
import com.documind.entity.Document;
import com.documind.entity.User;
import com.documind.enums.DocumentStatus;
import com.documind.exception.ChatResourceException;
import com.documind.repository.ChatMessageRepository;
import com.documind.repository.ConversationRepository;
import com.documind.repository.DocumentRepository;
import com.documind.repository.SourceCitationRepository;
import com.documind.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatServiceTest {
    @Mock private UserRepository users;
    @Mock private DocumentRepository documents;
    @Mock private ConversationRepository conversations;
    @Mock private ChatMessageRepository messages;
    @Mock private SourceCitationRepository citations;
    @Mock private RagServiceClient rag;
    @Mock private ChatRateLimiter rateLimiter;

    private ChatService service;

    // Creates the service with mocked persistence and RAG collaborators for isolated behavior checks.
    @BeforeEach
    void setUp() {
        service = new ChatService(users, documents, conversations, messages, citations, rag, rateLimiter);
    }

    // Uses only the authenticated owner and persists the completed answer pair.
    @Test
    void asksWithTrustedOwnerScopeAndPersistsExchange() {
        User owner = new User("owner@example.test", "Owner", "hash");
        Document ready = new Document(owner, "policy.pdf", "application/pdf", 10, "key");
        ReflectionTestUtils.setField(ready, "id", 12L);
        ready.markReady(1);
        when(users.findById(44L)).thenReturn(Optional.of(owner));
        when(documents.findReadyDocumentIdsByUserId(44L)).thenReturn(List.of(12L));
        when(documents.findByIdAndUser_Id(12L, 44L)).thenReturn(Optional.of(ready));
        when(conversations.save(any(Conversation.class))).thenAnswer(call -> {
            Conversation saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 99L);
            return saved;
        });
        when(messages.findTop10ByConversation_IdAndConversation_User_IdOrderByCreatedAtDescIdDesc(99L, 44L))
                .thenReturn(List.of());
        when(messages.save(any())).thenAnswer(call -> call.getArgument(0));
        when(rag.query(any())).thenReturn(new RagQueryResponse("24 days.", List.of(), true, false, null));

        var response = service.ask(44L, new ChatRequest(" How many days? ", 12L, null));

        ArgumentCaptor<RagQueryRequest> request = ArgumentCaptor.forClass(RagQueryRequest.class);
        verify(rag).query(request.capture());
        assertThat(request.getValue().userId()).isEqualTo(44L);
        assertThat(request.getValue().allowedDocumentIds()).containsExactly(12L);
        assertThat(request.getValue().documentId()).isEqualTo(12L);
        assertThat(request.getValue().question()).isEqualTo("How many days?");
        assertThat(response.answer()).isEqualTo("24 days.");
        assertThat(response.grounded()).isTrue();
        verify(messages, org.mockito.Mockito.times(2)).save(any());
    }

    // Rejects a selected document that is not ready before contacting RAG.
    @Test
    void rejectsDocumentThatIsNotReady() {
        User owner = new User("owner@example.test", "Owner", "hash");
        Document processing = new Document(owner, "policy.pdf", "application/pdf", 10, "key");
        when(users.findById(44L)).thenReturn(Optional.of(owner));
        when(documents.findReadyDocumentIdsByUserId(44L)).thenReturn(List.of());
        when(documents.findByIdAndUser_Id(12L, 44L)).thenReturn(Optional.of(processing));

        assertThat(processing.getStatus()).isEqualTo(DocumentStatus.PROCESSING);
        assertThatThrownBy(() -> service.ask(44L, new ChatRequest("question", 12L, null)))
                .isInstanceOf(ChatResourceException.class);
        verify(rag, never()).query(any());
    }

    // Returns the same not-found result for absent and non-owned conversations.
    @Test
    void hidesConversationOwnershipMismatch() {
        User owner = new User("owner@example.test", "Owner", "hash");
        when(users.findById(44L)).thenReturn(Optional.of(owner));
        when(documents.findReadyDocumentIdsByUserId(44L)).thenReturn(List.of());
        when(conversations.findByIdAndUser_Id(88L, 44L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.ask(44L, new ChatRequest("question", null, 88L)))
                .isInstanceOfSatisfying(ChatResourceException.class,
                        failure -> assertThat(failure.getKind()).isEqualTo(ChatResourceException.Kind.NOT_FOUND));
        verify(rag, never()).query(any());
    }
}
