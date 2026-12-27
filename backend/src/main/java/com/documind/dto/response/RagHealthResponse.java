/*
 * Represents readiness information returned by the internal RAG health endpoint.
 */
package com.documind.dto.response;

public record RagHealthResponse(String status, String vectorStore, String embeddingModel) { }
