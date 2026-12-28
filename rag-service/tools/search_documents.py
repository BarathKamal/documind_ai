"""Search tool bound to trusted scope outside any LLM-provided arguments."""
from guardrails.input_guardrail import is_prompt_injection, validate_question
from knowledge_base.retriever import Retriever
from schemas.internal.retrieval import RetrievalScope, RetrievedChunk


class SearchDocumentsTool:
    def __init__(self, retriever: Retriever, scope: RetrievalScope):
        self._retriever = retriever
        self._scope = scope

    def invoke(self, query: str) -> tuple[RetrievedChunk, ...]:
        query = validate_question(query)
        if is_prompt_injection(query):
            return ()
        return self._retriever.search(query, self._scope)
