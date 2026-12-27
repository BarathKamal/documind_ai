/*
 * Represents readiness information returned by the internal RAG health endpoint.
 */
package com.documind.dto.rag;

public record RagHealthResponse(String status, String vectorStore, String embeddingModel) { }
