"""Compose retrieval, contextual rewriting and conditional answering using LangChain."""
from collections.abc import Mapping, Sequence
from typing import Any

from langchain_core.runnables import RunnableBranch, RunnableLambda

from agents.answer_agent import AnswerAgent
from agents.query_rewriter import QueryRewriter
from agents.retriever_agent import RetrieverAgent
from agents.state import AgentState, ChatHistoryMessage
from guardrails.input_guardrail import is_prompt_injection, validate_question
from guardrails.output_guardrail import NO_CONTEXT_ANSWER, BLOCKED_ANSWER
from memory.context_manager import ContextManager
from models.token_limit import query_deadline, remaining_seconds
from observability.langfuse_tracing import trace_step
from schemas.internal.answer import AnswerResult
from schemas.internal.retrieval import RetrievalResult, RetrievalScope
from workflows.routing import route_retrieval


class AgentWorkflow:
    def __init__(self, retriever: RetrieverAgent, answerer: AnswerAgent,
                 context_manager: ContextManager | None = None, *,
                 rewriter: QueryRewriter | None = None, timeout_seconds: float = 25.0):
        self._retriever = retriever
        self._answerer = answerer
        self._context_manager = context_manager or ContextManager()
        self._rewriter = rewriter
        self._timeout_seconds = timeout_seconds
        self._answer_branch = RunnableBranch(
            (lambda state: route_retrieval(state["retrieval_result"]) == "answer",
             RunnableLambda(self._answer_node)),
            RunnableLambda(self._fallback_node))

    def invoke(self, question: str, scope: RetrievalScope,
               chat_history: Sequence[ChatHistoryMessage | Mapping[str, str]] = ()) -> AnswerResult:
        question = validate_question(question)
        with trace_step("query.workflow"), query_deadline(self._timeout_seconds):
            bounded_history = self._context_manager.prepare(chat_history)
            # Never send an obvious injection or empty trusted scope to any provider.
            if is_prompt_injection(question):
                retrieval = RetrievalResult(status="blocked", reason="prompt_injection")
            elif not scope.document_ids:
                retrieval = RetrievalResult(status="insufficient_context", reason="no_relevant_context")
            elif self._rewriter is None:
                with trace_step("query.retrieve"):
                    retrieval = self._retriever.retrieve(question, scope)
            else:
                with trace_step("query.rewrite"):
                    rewritten = self._rewriter.rewrite(question, bounded_history) if bounded_history else None
                def retry():
                    remaining_seconds(self._timeout_seconds)
                    with trace_step("query.retry_rewrite"):
                        return self._rewriter.rewrite(question, bounded_history,
                                                       previous_query=rewritten or question,
                                                       documents=self._retriever.list_documents(scope))
                with trace_step("query.retrieve"):
                    retrieval = self._retriever.retrieve(question, scope, rewritten_query=rewritten, retry_query=retry)
            state: AgentState = {"question": question, "scope": scope, "chat_history": bounded_history,
                                 "retrieval_result": retrieval, "answer_result": None}
            remaining_seconds(self._timeout_seconds)
            with trace_step("query.answer_or_fallback"):
                result = self._answer_branch.invoke(state)
            remaining_seconds(self._timeout_seconds)
            return result

    def _answer_node(self, state: dict[str, Any]) -> AnswerResult:
        result: RetrievalResult = state["retrieval_result"]
        history = [item.model_dump() for item in state["chat_history"]]
        return self._answerer.answer(state["question"], result.evidence, history)

    def _fallback_node(self, state: dict[str, Any]) -> AnswerResult:
        result: RetrievalResult = state["retrieval_result"]
        if result.status == "blocked":
            return AnswerResult(answer=BLOCKED_ANSWER, grounded=False, blocked=True, reason="prompt_injection")
        return AnswerResult(answer=NO_CONTEXT_ANSWER, grounded=False, blocked=False, reason="no_relevant_context")
