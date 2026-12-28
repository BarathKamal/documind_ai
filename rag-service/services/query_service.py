"""Application service boundary for the scoped two-agent workflow."""
from collections.abc import Mapping, Sequence

from agents.answer_agent import AnswerAgent
from agents.query_rewriter import QueryRewriter
from agents.retriever_agent import RetrieverAgent
from agents.state import ChatHistoryMessage
from memory.context_manager import ContextManager
from schemas.internal.answer import AnswerResult
from schemas.internal.retrieval import RetrievalScope
from workflows.agent_workflow import AgentWorkflow


class QueryService:
    def __init__(self, retriever: RetrieverAgent, answerer: AnswerAgent,
                 context_manager: ContextManager | None = None, *,
                 rewriter: QueryRewriter | None = None, timeout_seconds: float = 25.0):
        self._workflow = AgentWorkflow(retriever, answerer, context_manager,
                                       rewriter=rewriter, timeout_seconds=timeout_seconds)

    def query(self, question: str, scope: RetrievalScope,
              chat_history: Sequence[ChatHistoryMessage | Mapping[str, str]] = ()) -> AnswerResult:
        return self._workflow.invoke(question, scope, chat_history)
