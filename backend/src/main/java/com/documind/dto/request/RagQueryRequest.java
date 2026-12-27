/*
 * Defines the trusted request sent from Spring Boot to the internal RAG query API.
 */
package com.documind.dto.request;

import java.util.List;

public record RagQueryRequest(long userId, List<Long> allowedDocumentIds, Long documentId,
                              String question, List<ChatHistoryItem> chatHistory) {
    // Copies list fields to prevent mutation after request construction.
    public RagQueryRequest {
        allowedDocumentIds = List.copyOf(allowedDocumentIds);
        chatHistory = List.copyOf(chatHistory);
    }

    /* Carries one bounded history entry used for query disambiguation. */
    public record ChatHistoryItem(String role, String content) { }
}
