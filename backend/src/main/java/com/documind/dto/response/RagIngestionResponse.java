/*
 * Represents the internal FastAPI response returned only after durable indexing.
 * The Java gateway validates the returned owner, document, status and chunk count
 * before allowing DocumentService to mark MySQL metadata READY.
 */
package com.documind.dto.response;

public record RagIngestionResponse(Long documentId, Long userId, Integer chunkCount, String status) { }
