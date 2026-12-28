"""Validate the internal document ingestion metadata and response contract."""

from typing import Annotated, Literal

from pydantic import BaseModel, Field

# MySQL signed BIGINT IDs are positive and cannot exceed this bound.
PositiveId = Annotated[int, Field(gt=0, le=9_223_372_036_854_775_807)]


class IngestionMetadata(BaseModel):
    userId: PositiveId
    documentId: PositiveId
    filename: Annotated[str, Field(min_length=1, max_length=255)]


class IngestionResponse(BaseModel):
    # READY is returned only after successful persistent vector indexing.
    documentId: PositiveId
    userId: PositiveId
    chunkCount: Annotated[int, Field(gt=0)]
    status: Literal["READY"] = "READY"
