"""Application service boundary for scoped query execution through the agent workflow."""

from collections.abc import Mapping, Sequence

from agents.answer_agent import AnswerAgent
from agents.retriever_agent import RetrieverAgent
from agents.state import ChatHistoryMessage
from memory.context_manager import ContextManager
from schemas.internal.answer import AnswerResult
from schemas.internal.retrieval import RetrievalScope
from workflows.agent_workflow import AgentWorkflow


class QueryService:
    """Expose one validated application operation for answering a scoped question."""

    def __init__(self, retriever: RetrieverAgent, answerer: AnswerAgent,
                 context_manager: ContextManager | None = None) -> None:
        """Create the query service and its conditional agent workflow."""
        self._workflow = AgentWorkflow(retriever, answerer, context_manager)

    def query(self, question: str, scope: RetrievalScope,
              chat_history: Sequence[ChatHistoryMessage | Mapping[str, str]] = ()) -> AnswerResult:
        """Run a question through scoped retrieval and evidence-conditioned answering."""
        return self._workflow.invoke(question, scope, chat_history)
