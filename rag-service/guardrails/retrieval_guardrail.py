"""Verify Chroma provenance and relevance before any evidence reaches an agent."""
from math import isfinite

from pydantic import ValidationError

from exceptions.retrieval_exceptions import RetrievalIntegrityError
from schemas.internal.document_chunk import DocumentChunk
from schemas.internal.retrieval import RetrievalScope, RetrievedChunk


def normalize_score(distance: float) -> float:
    if not isinstance(distance, (int, float)) or not isfinite(distance) or not -0.0001 <= distance <= 2.0001:
        raise RetrievalIntegrityError()
    return max(0.0, min(1.0, 1.0 - distance))


def validate_evidence(chunk_id: str, text: str, metadata: dict, score: float,
                      scope: RetrievalScope, embedding_model: str) -> RetrievedChunk:
    try:
        # Ignore Chroma-only revision metadata when reading the existing chunk contract.
        fields = {key: metadata[key] for key in ("user_id", "document_id", "filename", "page",
                                                 "chunk_index", "source_type", "embedding_model")}
        chunk = DocumentChunk(id=chunk_id, text=text, **fields)
        if (type(metadata["user_id"]) is not int or type(metadata["document_id"]) is not int
                or chunk.user_id != scope.user_id or chunk.document_id not in scope.document_ids
                or chunk.embedding_model != embedding_model
                or chunk.id != f"u{chunk.user_id}-d{chunk.document_id}-c{chunk.chunk_index + 1:04d}"
                or (chunk.source_type == "pdf" and chunk.page < 1)
                or (chunk.source_type != "pdf" and chunk.page != 0)
                or not chunk.text.strip()):
            raise RetrievalIntegrityError()
        return RetrievedChunk(chunk_id=chunk.id, user_id=chunk.user_id, document_id=chunk.document_id,
                              filename=chunk.filename, page=chunk.page, text=chunk.text, score=score)
    except (KeyError, TypeError, ValidationError) as error:
        raise RetrievalIntegrityError() from error
