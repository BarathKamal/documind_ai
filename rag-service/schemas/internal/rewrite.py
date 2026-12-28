"""The model may propose only query text, never trusted scope or tool parameters."""
from typing import Annotated

from pydantic import BaseModel, ConfigDict, Field


class RewrittenQuery(BaseModel):
    model_config = ConfigDict(extra="forbid")
    query: Annotated[str, Field(min_length=1, max_length=1000)] | None
