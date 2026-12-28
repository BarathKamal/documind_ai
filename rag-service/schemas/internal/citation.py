"""Build source metadata from validated retrieved evidence."""
from typing import Annotated

from pydantic import BaseModel, ConfigDict, Field

from schemas.internal.retrieval import PositiveId, RetrievedChunk


class Citation(BaseModel):
    model_config = ConfigDict(frozen=True)

    document_id: PositiveId = Field(serialization_alias="documentId")
    document: str
    page: Annotated[int, Field(gt=0)] | None = None
    chunk_id: str = Field(serialization_alias="chunkId")
    score: Annotated[float, Field(ge=0, le=1)] | None = None

    @classmethod
    def from_evidence(cls, chunk: RetrievedChunk) -> "Citation":
        return cls(document_id=chunk.document_id, document=chunk.filename,
                   page=chunk.page or None, chunk_id=chunk.chunk_id, score=chunk.score)
