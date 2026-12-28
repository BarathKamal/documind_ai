"""List indexed documents within the same immutable authenticated scope."""
from knowledge_base.retriever import Retriever
from schemas.internal.retrieval import IndexedDocument, RetrievalScope


class ListDocumentsTool:
    def __init__(self, retriever: Retriever, scope: RetrievalScope):
        self._retriever = retriever
        self._scope = scope

    def invoke(self) -> tuple[IndexedDocument, ...]:
        return self._retriever.list_documents(self._scope)
