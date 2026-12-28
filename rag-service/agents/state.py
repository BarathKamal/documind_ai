"""Typed state shared by the DocuMind retrieval and answer workflow nodes."""

from typing import Annotated, Literal, TypedDict

from pydantic import BaseModel, ConfigDict, Field

from schemas.internal.answer import AnswerResult
from schemas.internal.retrieval import RetrievalResult, RetrievalScope


class ChatHistoryMessage(BaseModel):
    """One transient, already-persisted Spring Boot conversation message."""

    model_config = ConfigDict(frozen=True, extra="forbid")

    role: Literal["USER", "ASSISTANT"]
    content: Annotated[str, Field(min_length=1)]


class AgentState(TypedDict):
    """Complete workflow state passed between retrieval and answer nodes."""

    question: str
    scope: RetrievalScope
    chat_history: tuple[ChatHistoryMessage, ...]
    retrieval_result: RetrievalResult | None
    answer_result: AnswerResult | None
