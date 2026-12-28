"""Define the dependency readiness response exposed by the internal health API."""

from typing import Literal

from pydantic import BaseModel


class HealthResponse(BaseModel):
    """Report overall service, vector store and embedding model readiness."""

    status: Literal["UP"]
    vectorStore: Literal["UP"]
    embeddingModel: Literal["READY"]
