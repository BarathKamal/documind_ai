"""Define the sequence of loading, token-aware chunking and local embedding generation."""

from knowledge_base.ingestion import prepare_document


class IngestionWorkflow:
    def __init__(self, embeddings, chunk_size: int = 500, overlap: int = 50):
        if chunk_size < 1 or not 0 <= overlap < chunk_size:
            raise ValueError("Chunk size must be positive and overlap must be smaller than the chunk size.")
        self._embeddings = embeddings
        self._chunk_size = chunk_size
        self._overlap = overlap

    def run(self, data: bytes, filename: str, content_type: str | None, user_id: int, document_id: int):
        # Knowledge-base functions perform reusable work; the workflow determines its order.
        return prepare_document(data, filename, content_type, user_id, document_id,
                                self._embeddings, self._chunk_size, self._overlap)
