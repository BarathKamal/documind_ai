"""Independent Retriever Agent evidence stage and bounded search retry.

The future shared OpenAI/context adapter provides contextual rewrites and a retry
query. This module enforces the trusted scope and never generates final answers.
"""
from collections.abc import Callable

from guardrails.input_guardrail import is_prompt_injection, validate_question
from knowledge_base.retriever import Retriever
from schemas.internal.retrieval import RetrievalResult, RetrievalScope
from tools.list_documents import ListDocumentsTool
from tools.search_documents import SearchDocumentsTool


class RetrieverAgent:
    def __init__(self, retriever: Retriever):
        self._retriever = retriever

    def list_documents(self, scope: RetrievalScope):
        return ListDocumentsTool(self._retriever, scope).invoke()

    def retrieve(self, question: str, scope: RetrievalScope, *,
                 rewritten_query: str | None = None,
                 retry_query: Callable[[], str | None] | None = None) -> RetrievalResult:
        question = validate_question(question)
        if is_prompt_injection(question):
            return RetrievalResult(status="blocked", reason="prompt_injection")
        if not scope.document_ids:
            return RetrievalResult(status="insufficient_context", reason="no_relevant_context")
        query = validate_question(rewritten_query if rewritten_query is not None else question)
        if is_prompt_injection(query):
            return RetrievalResult(status="blocked", reason="prompt_injection")

        search = SearchDocumentsTool(self._retriever, scope)
        evidence = search.invoke(query)
        attempts = 1
        if not evidence and retry_query is not None:
            candidate = retry_query()
            if candidate is not None:
                candidate = validate_question(candidate)
                if is_prompt_injection(candidate):
                    return RetrievalResult(status="blocked", attempts=attempts, reason="prompt_injection")
                if candidate.casefold() != query.casefold():
                    evidence = search.invoke(candidate)
                    attempts += 1
        if evidence:
            return RetrievalResult(status="relevant", evidence=evidence, attempts=attempts)
        return RetrievalResult(status="insufficient_context", attempts=attempts, reason="no_relevant_context")
