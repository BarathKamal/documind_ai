/*
 * Represents the ordered message history returned for one conversation,
 * including citations attached to assistant messages.
 */
package com.documind.dto.response;

import java.time.Instant;
import java.util.List;

public record ConversationHistoryResponse(Conversation conversation, List<Message> items,
                                          int page, int size, long totalElements, int totalPages) {
    // Normalizes message collections so callers always receive an immutable list.
    public ConversationHistoryResponse {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /* Identifies a conversation and its display title in the history response. */
    public record Conversation(Long id, String title) { }

    /* Represents one ordered chat message and any saved answer metadata. */
    public record Message(Long id, String role, String content, Instant createdAt,
                          List<ChatResponse.Citation> sources, Boolean grounded, Boolean blocked, String reason) {
        // Normalizes citation collections so each message has a safe immutable list.
        public Message {
            sources = sources == null ? List.of() : List.copyOf(sources);
        }
    }
}
