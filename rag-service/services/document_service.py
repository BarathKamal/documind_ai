"""Handle idempotent vector deletion for the exact trusted owner/document scope."""

from knowledge_base.vector_store import ChromaVectorStore
from observability.langfuse_tracing import trace_step
from schemas.api.documents import DocumentScope


class DocumentService:
    def __init__(self, vector_store: ChromaVectorStore):
        self._vectors = vector_store

    def delete(self, scope: DocumentScope) -> None:
        # The store enforces both filters and synchronizes with active ingest operations.
        with trace_step("document.delete_vectors"):
            self._vectors.delete(scope.userId, scope.documentId)
