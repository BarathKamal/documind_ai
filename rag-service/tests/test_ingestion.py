"""Verify the independent document workflow against real persistent ChromaDB."""

import pytest
from pydantic import ValidationError

from exceptions.document_exceptions import DocumentError
from schemas.api.documents import DocumentScope
from schemas.api.ingestion import IngestionMetadata
from services.document_service import DocumentService
from services.ingestion_service import IngestionService
from workflows.ingestion_workflow import IngestionWorkflow


def make_service(embeddings, vector_store):
    return IngestionService(IngestionWorkflow(embeddings, chunk_size=8, overlap=2), vector_store)


def test_ingestion_preserves_scope_and_replaces_previous_chunks(embeddings, vector_store):
    service = make_service(embeddings, vector_store)
    metadata = IngestionMetadata(userId=101, documentId=25, filename="policy.txt")
    data = b"Employees receive annual leave. Approval is required before taking leave."
    first = service.ingest(metadata, "text/plain", data)
    assert first.status == "READY"
    assert first.chunkCount > 1
    rows = vector_store._collection.get(include=["documents", "metadatas"])
    assert len(rows["ids"]) == first.chunkCount
    assert all(row["user_id"] == 101 and row["document_id"] == 25 for row in rows["metadatas"])
    assert all(row["filename"] == "policy.txt" and row["page"] == 0 for row in rows["metadatas"])

    second = service.ingest(metadata, "text/plain", b"Revised policy")
    assert second.chunkCount == 1
    assert vector_store._collection.get()["ids"] == ["u101-d25-c0001"]
    DocumentService(vector_store).delete(DocumentScope(userId=101, documentId=25))
    DocumentService(vector_store).delete(DocumentScope(userId=101, documentId=25))
    assert vector_store._collection.count() == 0


@pytest.mark.parametrize(
    ("filename", "mime", "data", "status"),
    [
        ("empty.txt", "text/plain", b"", 400),
        ("bad.pdf", "application/pdf", b"not a PDF", 400),
        ("unknown.exe", "application/octet-stream", b"x", 415),
        ("policy.txt", "application/pdf", b"plain text", 415),
        ("empty.txt", "text/plain", b"   ", 422),
        ("binary.txt", "text/plain", b"\xff", 422),
        ("large.txt", "text/plain", b"x" * (10 * 1024 * 1024 + 1), 413),
    ],
    ids=["empty", "invalid-pdf", "unsupported", "mime-mismatch", "blank", "invalid-utf8", "oversize"],
)
def test_invalid_files_do_not_mutate_vectors(embeddings, vector_store, filename, mime, data, status):
    service = make_service(embeddings, vector_store)
    good = IngestionMetadata(userId=1, documentId=2, filename="good.txt")
    service.ingest(good, "text/plain", b"previous data")
    with pytest.raises(DocumentError) as error:
        service.ingest(IngestionMetadata(userId=1, documentId=2, filename=filename), mime, data)
    assert error.value.status == status
    assert vector_store._collection.get()["ids"] == ["u1-d2-c0001"]


@pytest.mark.parametrize("invalid", [0, -1, 9_223_372_036_854_775_808])
def test_document_scope_rejects_invalid_ids(invalid):
    with pytest.raises(ValidationError):
        DocumentScope(userId=invalid, documentId=25)
    with pytest.raises(ValidationError):
        IngestionMetadata(userId=101, documentId=invalid, filename="policy.txt")


def test_invalid_chunk_config_is_rejected(embeddings):
    with pytest.raises(ValueError):
        IngestionWorkflow(embeddings, chunk_size=50, overlap=50)
