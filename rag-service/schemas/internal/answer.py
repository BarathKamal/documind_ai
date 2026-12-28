"""Typed answer-agent output and citation provenance for the RAG workflow."""

from typing import Annotated

from pydantic import BaseModel, ConfigDict, Field

from schemas.internal.citation import Citation


class AnswerResult(BaseModel):
    """Structured answer and safety outcome produced by the Answer Agent."""

    model_config = ConfigDict(frozen=True)

    answer: Annotated[str, Field(min_length=1)]
    sources: tuple[Citation, ...] = ()
    grounded: bool
    blocked: bool
    reason: Annotated[str, Field(min_length=1, max_length=64)] | None = None
