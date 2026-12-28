"""Define the validated internal query request and response JSON contracts."""

from typing import Annotated

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator

from agents.state import ChatHistoryMessage
from schemas.internal.retrieval import PositiveId


class QueryRequest(BaseModel):
    """Carry Spring Boot's trusted user/document scope and transient chat context."""

    model_config = ConfigDict(extra="forbid")

    userId: PositiveId
    allowedDocumentIds: tuple[PositiveId, ...]
    documentId: PositiveId | None = None
    question: Annotated[str, Field(min_length=1, max_length=1000)]
    chatHistory: tuple[ChatHistoryMessage, ...] = ()

    @field_validator("question")
    @classmethod
    def question_must_not_be_blank(cls, question: str) -> str:
        """Trim question whitespace and reject a value with no usable text."""
        value = question.strip()
        if not value:
            raise ValueError("Question must contain non-whitespace text.")
        return value

    @model_validator(mode="after")
    def selected_document_must_be_allowed(self) -> "QueryRequest":
        """Reject a selected document unless it is included in the trusted allowlist."""
        if self.documentId is not None and self.documentId not in self.allowedDocumentIds:
            raise ValueError("Selected document is outside the authorized scope.")
        return self


class QuerySource(BaseModel):
    """Expose citation metadata derived from evidence accepted by the Answer Agent."""

    model_config = ConfigDict(from_attributes=True)

    documentId: PositiveId
    document: Annotated[str, Field(min_length=1)]
    page: Annotated[int, Field(gt=0)] | None = None
    chunkId: Annotated[str, Field(min_length=1)]
    score: Annotated[float, Field(ge=0, le=1)] | None = None


class QueryResponse(BaseModel):
    """Return the answer, verified sources and grounding/safety outcome."""

    answer: Annotated[str, Field(min_length=1)]
    sources: tuple[QuerySource, ...]
    grounded: bool
    blocked: bool
    reason: Annotated[str, Field(min_length=1, max_length=64)] | None = None
