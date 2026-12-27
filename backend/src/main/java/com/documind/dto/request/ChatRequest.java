/*
 * Defines the validated public request payload for asking a question in a
 * conversation, with optional document and conversation selection.
 */
package com.documind.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record ChatRequest(
        @NotBlank @Size(min = 1, max = 1000) String question,
        @Positive Long documentId,
        @Positive Long conversationId
) {
    // Trims question whitespace so validation and downstream prompts use the same content.
    public ChatRequest {
        if (question != null) question = question.strip();
    }

    // Redacts the question so it cannot be exposed by accidental request logging.
    @Override
    public String toString() {
        return "ChatRequest[question=redacted, documentId=" + documentId + ", conversationId=" + conversationId + "]";
    }
}
