"""Typed document pages and indexed chunks with citation provenance."""

from typing import Annotated, Literal
from pydantic import BaseModel, ConfigDict, Field

PositiveId = Annotated[int, Field(gt=0, le=9_223_372_036_854_775_807)]


class SourcePage(BaseModel):
    model_config = ConfigDict(frozen=True)

    text: str
    page: Annotated[int, Field(ge=0)]


class DocumentChunk(BaseModel):
    model_config = ConfigDict(frozen=True)

    id: str
    text: Annotated[str, Field(min_length=1)]
    user_id: PositiveId
    document_id: PositiveId
    filename: Annotated[str, Field(min_length=1, max_length=255)]
    page: Annotated[int, Field(ge=0)]
    chunk_index: Annotated[int, Field(ge=0)]
    source_type: Literal["pdf", "docx", "txt"]
    embedding_model: Annotated[str, Field(min_length=1)]

    def metadata(self) -> dict[str, str | int]:
        """Return scalar metadata supported by ChromaDB filters and citations."""
        return {
            "user_id": self.user_id,
            "document_id": self.document_id,
            "filename": self.filename,
            "page": self.page,
            "chunk_index": self.chunk_index,
            "source_type": self.source_type,
            "embedding_model": self.embedding_model,
        }
