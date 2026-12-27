package com.documind.client;

import org.springframework.core.io.Resource;

/** Contract for scoped ingestion and deletion, implemented by the FastAPI integration in Phase 6. */
public interface DocumentVectorGateway {

    int ingest(long userId, long documentId, String filename, Resource file);

    void delete(long userId, long documentId);
}
