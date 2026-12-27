/*
 * Models the structured answer and evidence returned by the internal RAG query API.
 */
package com.documind.dto.response;

import java.util.List;

public record RagQueryResponse(String answer, List<Source> sources, boolean grounded,
                               boolean blocked, String reason) {
    // Copies source data to prevent mutation after response construction.
    public RagQueryResponse {
        sources = sources == null ? List.of() : List.copyOf(sources);
    }

    /* Represents one verified evidence reference returned by FastAPI. */
    public record Source(Long documentId, String document, Integer page, String chunkId, Double score) { }
}
