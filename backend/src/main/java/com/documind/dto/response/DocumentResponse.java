package com.documind.dto.response;

import com.documind.entity.Document;
import com.documind.enums.DocumentStatus;

import java.time.Instant;

public record DocumentResponse(
        Long id, String filename, String mimeType, long sizeBytes, DocumentStatus status,
        boolean deletionPending, int chunkCount, String failureReason, Instant createdAt, Instant updatedAt
) {
    public static DocumentResponse from(Document document) {
        return new DocumentResponse(document.getId(), document.getFilename(), document.getMimeType(),
                document.getSizeBytes(), document.getStatus(), document.isDeletionPending(),
                document.getChunkCount(), document.getFailureReason(), document.getCreatedAt(), document.getUpdatedAt());
    }
}
