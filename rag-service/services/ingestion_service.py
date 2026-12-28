"""Handle the internal ingestion business operation and persistent indexing result."""

from knowledge_base.vector_store import ChromaVectorStore
from schemas.api.ingestion import IngestionMetadata, IngestionResponse
from workflows.ingestion_workflow import IngestionWorkflow


class IngestionService:
    def __init__(self, workflow: IngestionWorkflow, vector_store: ChromaVectorStore):
        self._workflow = workflow
        self._vectors = vector_store

    def ingest(self, metadata: IngestionMetadata, content_type: str | None, data: bytes) -> IngestionResponse:
        # Serialize ingestion and deletion for this document for the entire preparation and write sequence.
        with self._vectors.scope_lock(metadata.userId, metadata.documentId):
            chunks, embeddings = self._workflow.run(data, metadata.filename, content_type,
                                                   metadata.userId, metadata.documentId)
            self._vectors.replace(metadata.userId, metadata.documentId, chunks, embeddings)

        # READY means ChromaDB accepted every chunk; Spring Boot can persist this count.
        return IngestionResponse(documentId=metadata.documentId, userId=metadata.userId, chunkCount=len(chunks))
