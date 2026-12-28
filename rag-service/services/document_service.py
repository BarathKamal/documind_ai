"""Handle idempotent vector deletion for the exact trusted owner/document scope."""

from knowledge_base.vector_store import ChromaVectorStore
from schemas.api.documents import DocumentScope


class DocumentService:
    def __init__(self, vector_store: ChromaVectorStore):
        self._vectors = vector_store

    def delete(self, scope: DocumentScope) -> None:
        # The store enforces both filters and synchronizes with active ingest operations.
        self._vectors.delete(scope.userId, scope.documentId)
