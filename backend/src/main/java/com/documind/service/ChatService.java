/*
 * Coordinates owner-scoped chat queries, bounded conversation context, and
 * transactional persistence of answers and citation snapshots.
 */
package com.documind.service;

import com.documind.client.RagServiceClient;
import com.documind.dto.request.ChatRequest;
import com.documind.dto.request.RagQueryRequest;
import com.documind.dto.response.ChatResponse;
import com.documind.dto.response.ConversationHistoryResponse;
import com.documind.dto.response.ConversationSummary;
import com.documind.dto.response.PageResponse;
import com.documind.entity.ChatMessage;
import com.documind.entity.Conversation;
import com.documind.entity.Document;
import com.documind.entity.SourceCitation;
import com.documind.entity.User;
import com.documind.enums.DocumentStatus;
import com.documind.enums.MessageRole;
import com.documind.exception.ChatResourceException;
import com.documind.exception.ChatResourceException.Kind;
import com.documind.repository.ChatMessageRepository;
import com.documind.repository.ConversationRepository;
import com.documind.repository.DocumentRepository;
import com.documind.repository.SourceCitationRepository;
import com.documind.repository.UserRepository;
import com.documind.dto.response.RagQueryResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ChatService {
    private final UserRepository users;
    private final DocumentRepository documents;
    private final ConversationRepository conversations;
    private final ChatMessageRepository messages;
    private final SourceCitationRepository citations;
    private final RagServiceClient rag;
    private final ChatRateLimiter rateLimiter;

    // Wires owner-scoped persistence repositories and the internal RAG client.
    public ChatService(UserRepository users, DocumentRepository documents, ConversationRepository conversations,
                       ChatMessageRepository messages, SourceCitationRepository citations, RagServiceClient rag,
                       ChatRateLimiter rateLimiter) {
        this.users = users;
        this.documents = documents;
        this.conversations = conversations;
        this.messages = messages;
        this.citations = citations;
        this.rag = rag;
        this.rateLimiter = rateLimiter;
    }

    // Validates ownership, sends trusted scope to RAG, and saves the completed exchange atomically.
    @Transactional
    public ChatResponse ask(long userId, ChatRequest request) {
        rateLimiter.check(userId);
        User user = users.findById(userId).orElseThrow(() -> new ChatResourceException(Kind.NOT_FOUND));
        List<Long> allowed = documents.findReadyDocumentIdsByUserId(userId);
        if (request.documentId() != null) {
            Document selected = documents.findByIdAndUser_Id(request.documentId(), userId)
                    .orElseThrow(() -> new ChatResourceException(Kind.NOT_FOUND));
            if (selected.getStatus() != DocumentStatus.READY || selected.isDeletionPending()) {
                throw new ChatResourceException(Kind.DOCUMENT_NOT_READY);
            }
            allowed = List.of(selected.getId());
        }
        Conversation conversation = request.conversationId() == null
                ? conversations.save(new Conversation(user, title(request.question())))
                : conversations.findByIdAndUser_Id(request.conversationId(), userId)
                    .orElseThrow(() -> new ChatResourceException(Kind.NOT_FOUND));
        List<RagQueryRequest.ChatHistoryItem> history = messages
                .findTop10ByConversation_IdAndConversation_User_IdOrderByCreatedAtDescIdDesc(
                        conversation.getId(), userId).stream().sorted((a, b) -> {
                    int time = a.getCreatedAt().compareTo(b.getCreatedAt());
                    return time != 0 ? time : a.getId().compareTo(b.getId());
                }).map(message -> new RagQueryRequest.ChatHistoryItem(message.getRole().name(), message.getContent())).toList();
        RagQueryResponse answer = rag.query(new RagQueryRequest(userId, allowed, request.documentId(),
                request.question(), history));
        ChatMessage userMessage = messages.save(new ChatMessage(conversation, MessageRole.USER,
                request.question(), null, null, null));
        ChatMessage assistant = messages.save(new ChatMessage(conversation, MessageRole.ASSISTANT,
                answer.answer(), answer.grounded(), answer.blocked(), answer.reason()));
        List<ChatResponse.Citation> responseSources = answer.sources().stream().map(source -> {
            Document document = source.documentId() == null ? null : documents
                    .findByIdAndUser_Id(source.documentId(), userId).orElse(null);
            citations.save(new SourceCitation(assistant, document, source.document(), source.page(),
                    source.chunkId(), source.score()));
            return new ChatResponse.Citation(source.documentId(), source.document(), source.page(),
                    source.chunkId(), source.score());
        }).toList();
        return new ChatResponse(conversation.getId(), assistant.getId(), answer.answer(), responseSources,
                answer.grounded(), answer.blocked(), answer.reason());
    }

    // Returns an owner-scoped paginated conversation list or conversation message page.
    @Transactional(readOnly = true)
    public Object history(long userId, Long conversationId, int page, int size) {
        PageRequest pageable = PageRequest.of(page, size);
        if (conversationId == null) {
            Page<Conversation> result = conversations.findAllByUser_IdOrderByUpdatedAtDescIdDesc(userId, pageable);
            return PageResponse.from(result.map(c -> new ConversationSummary(
                    c.getId(), c.getTitle(), c.getCreatedAt(), c.getUpdatedAt())));
        }
        Conversation conversation = conversations.findByIdAndUser_Id(conversationId, userId)
                .orElseThrow(() -> new ChatResourceException(Kind.NOT_FOUND));
        Page<ChatMessage> result = messages
                .findAllByConversation_IdAndConversation_User_IdOrderByCreatedAtAscIdAsc(conversationId, userId, pageable);
        var items = result.getContent().stream().map(message -> {
            List<ChatResponse.Citation> sources = message.getRole() == MessageRole.ASSISTANT
                    ? citations.findAllByMessage_IdOrderByIdAsc(message.getId()).stream().map(c ->
                    new ChatResponse.Citation(c.getDocument() == null ? null : c.getDocument().getId(),
                            c.getDocumentName(), c.getPage(), c.getChunkId(), c.getScore())).toList() : List.<ChatResponse.Citation>of();
            return new ConversationHistoryResponse.Message(message.getId(), message.getRole().name(),
                    message.getContent(), message.getCreatedAt(), sources,
                    message.getGrounded(), message.getBlocked(), message.getReason());
        }).toList();
        return new ConversationHistoryResponse(new ConversationHistoryResponse.Conversation(
                conversation.getId(), conversation.getTitle()), items, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    // Creates the bounded conversation title from the opening question.
    private String title(String question) {
        return question.length() <= 160 ? question : question.substring(0, 157) + "...";
    }
}
