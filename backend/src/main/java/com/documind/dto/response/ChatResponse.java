/*
 * Represents an answer returned by the chat API, including its outcome and
 * source citations.
 */
package com.documind.dto.response;

import java.util.List;

public record ChatResponse(Long conversationId, Long messageId, String answer, List<Citation> sources,
                           boolean grounded, boolean blocked, String reason) {
    // Normalizes citation collections so callers always receive an immutable list.
    public ChatResponse {
        sources = sources == null ? List.of() : List.copyOf(sources);
    }

    /* Identifies a source passage supporting the generated answer. */
    public record Citation(Long documentId, String document, Integer page, String chunkId, Double score) { }
}
