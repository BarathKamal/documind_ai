"""Validate the owner and document scope supplied for internal vector deletion."""

from pydantic import BaseModel

from schemas.api.ingestion import PositiveId


class DocumentScope(BaseModel):
    userId: PositiveId
    documentId: PositiveId
