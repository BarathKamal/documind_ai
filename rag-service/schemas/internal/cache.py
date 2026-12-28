"""Configuration and typed payload for the retrieval-only semantic cache."""
from typing import Annotated

from pydantic import BaseModel, ConfigDict, Field


class CachePolicy(BaseModel):
    model_config = ConfigDict(frozen=True)

    similarity_threshold: Annotated[float, Field(gt=0, le=1)] = 0.97
    ttl_seconds: Annotated[int, Field(ge=1, le=86400)] = 900


class CacheEntry(BaseModel):
    model_config = ConfigDict(frozen=True)

    chunk_ids: Annotated[tuple[str, ...], Field(min_length=1, max_length=50)]
    expires_at: float
