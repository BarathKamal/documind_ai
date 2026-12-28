"""Compose retrieval, conditional routing, and answer generation as a LangChain runnable."""

from collections.abc import Mapping, Sequence
from typing import Any

from langchain_core.runnables import RunnableBranch, RunnableLambda

from agents.answer_agent import AnswerAgent
from agents.retriever_agent import RetrieverAgent
from agents.state import AgentState, ChatHistoryMessage
from memory.context_manager import ContextManager
from schemas.internal.answer import AnswerResult
from schemas.internal.retrieval import RetrievalResult, RetrievalScope
from workflows.routing import route_retrieval

NO_CONTEXT_ANSWER = "I could not find this in your documents."
BLOCKED_ANSWER = "I cannot help with that request. Please ask a question about your documents."


class AgentWorkflow:
    """Run the Retriever Agent and conditionally invoke the Answer Agent."""

    def __init__(self, retriever: RetrieverAgent, answerer: AnswerAgent,
                 context_manager: ContextManager | None = None) -> None:
        """Create a workflow with retrieval, answer, and bounded-history collaborators."""
        self._retriever = retriever
        self._answerer = answerer
        self._context_manager = context_manager or ContextManager()
        self._answer_branch = RunnableBranch(
            (lambda state: route_retrieval(state["retrieval_result"]) == "answer",
             RunnableLambda(self._answer_node)),
            RunnableLambda(self._fallback_node),
        )

    def invoke(self, question: str, scope: RetrievalScope,
               chat_history: Sequence[ChatHistoryMessage | Mapping[str, str]] = ()) -> AnswerResult:
        """Build workflow state, retrieve scoped evidence, and run the conditional answer branch."""
        bounded_history = self._context_manager.prepare(chat_history)
        retrieval_result = self._retriever.retrieve(question, scope)
        state: AgentState = {
            "question": question,
            "scope": scope,
            "chat_history": bounded_history,
            "retrieval_result": retrieval_result,
            "answer_result": None,
        }
        return self._answer_branch.invoke(state)

    def _answer_node(self, state: dict[str, Any]) -> AnswerResult:
        """Pass retrieved evidence and bounded history to the Answer Agent."""
        result: RetrievalResult = state["retrieval_result"]
        history = [item.model_dump() for item in state["chat_history"]]
        return self._answerer.answer(state["question"], result.evidence, history)

    def _fallback_node(self, state: dict[str, Any]) -> AnswerResult:
        """Return an exact safe fallback without invoking the Answer Agent."""
        result: RetrievalResult = state["retrieval_result"]
        if result.status == "blocked":
            return AnswerResult(answer=BLOCKED_ANSWER, grounded=False, blocked=True,
                                reason="prompt_injection")
        return AnswerResult(answer=NO_CONTEXT_ANSWER, grounded=False, blocked=False,
                            reason="no_relevant_context")
