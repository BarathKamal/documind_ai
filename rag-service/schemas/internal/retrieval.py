"""Trusted internal retrieval contracts independent of the HTTP and LLM layers."""
from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field, StrictInt, model_validator

PositiveId = Annotated[StrictInt, Field(gt=0, le=9_223_372_036_854_775_807)]


class RetrievalScope(BaseModel):
    """Spring Boot supplies the authenticated user and READY document IDs."""
    model_config = ConfigDict(frozen=True, extra="forbid")

    user_id: PositiveId
    allowed_document_ids: tuple[PositiveId, ...]
    document_id: PositiveId | None = None

    @model_validator(mode="after")
    def selected_document_must_be_allowed(self):
        if self.document_id is not None and self.document_id not in self.allowed_document_ids:
            raise ValueError("Selected document is outside the authorized scope.")
        return self

    @property
    def document_ids(self) -> tuple[int, ...]:
        if self.document_id is not None:
            return (self.document_id,)
        return tuple(sorted(set(self.allowed_document_ids)))


class RetrievalPolicy(BaseModel):
    model_config = ConfigDict(frozen=True)

    top_k: Annotated[int, Field(ge=1, le=50)] = 5
    min_score: Annotated[float, Field(gt=0, le=1)] = 0.35


class RetrievedChunk(BaseModel):
    model_config = ConfigDict(frozen=True, extra="forbid")

    chunk_id: str
    user_id: PositiveId
    document_id: PositiveId
    filename: Annotated[str, Field(min_length=1, max_length=255)]
    page: Annotated[int, Field(ge=0)]
    text: Annotated[str, Field(min_length=1)]
    score: Annotated[float, Field(ge=0, le=1)]


class IndexedDocument(BaseModel):
    model_config = ConfigDict(frozen=True)

    document_id: PositiveId
    filename: str


class RetrievalResult(BaseModel):
    model_config = ConfigDict(frozen=True)

    status: Literal["relevant", "insufficient_context", "blocked"]
    evidence: tuple[RetrievedChunk, ...] = ()
    attempts: Annotated[int, Field(ge=0, le=2)] = 0
    reason: Literal["no_relevant_context", "prompt_injection"] | None = None

    @model_validator(mode="after")
    def consistent_outcome(self):
        if self.status == "relevant":
            if not self.evidence or self.reason is not None or self.attempts == 0:
                raise ValueError("Relevant outcome requires evidence.")
        elif self.evidence:
            raise ValueError("Blocked or insufficient outcomes must have no evidence.")
        elif (self.status == "blocked" and self.reason != "prompt_injection"
              or self.status == "insufficient_context" and self.reason != "no_relevant_context"):
            raise ValueError("Outcome and reason must agree.")
        return self
