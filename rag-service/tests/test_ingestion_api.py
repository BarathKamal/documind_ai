"""Verify the real ingestion/deletion HTTP contract and owner isolation."""
from fastapi.testclient import TestClient
import pytest

from app.dependencies import get_document_service, get_ingestion_service
from app.main import app
from services.document_service import DocumentService
from services.ingestion_service import IngestionService
from utils.validators import MAX_DOCUMENT_BYTES
from workflows.ingestion_workflow import IngestionWorkflow

HEADERS = {"X-Service-Token": "internal-test-token"}


@pytest.fixture
def client(vector_store, embeddings):
    app.dependency_overrides[get_ingestion_service] = lambda: IngestionService(IngestionWorkflow(embeddings), vector_store)
    app.dependency_overrides[get_document_service] = lambda: DocumentService(vector_store)
    try:
        with TestClient(app) as client:
            yield client
    finally:
        app.dependency_overrides.clear()


def upload(client, user_id=1, document_id=10, filename="policy.txt", content=b"Annual leave is 24 days.",
           mime="text/plain", headers=HEADERS):
    return client.post("/ingest", headers=headers, data={"userId": user_id, "documentId": document_id,
                                                         "filename": filename},
                       files={"file": (filename, content, mime)})


def test_authenticated_ingestion_and_scoped_idempotent_delete(client, vector_store):
    assert upload(client, headers={}).status_code == 401
    assert upload(client, headers={"X-Service-Token": "bad"}).status_code == 401
    first = upload(client)
    assert first.status_code == 200
    assert first.json() == {"documentId": 10, "userId": 1, "chunkCount": 1, "status": "READY"}
    assert upload(client, user_id=2).status_code == 200
    assert upload(client, content=b"Updated policy").status_code == 200
    assert client.delete("/documents/10?userId=1").status_code == 401
    assert client.delete("/documents/10?userId=1", headers=HEADERS).status_code == 204
    assert client.delete("/documents/10?userId=1", headers=HEADERS).status_code == 204
    assert vector_store._collection.get()["ids"] == ["u2-d10-c0001"]


@pytest.mark.parametrize(("filename", "mime", "data", "status"), [
    ("empty.txt", "text/plain", b"", 400),
    ("bad.pdf", "application/pdf", b"not a PDF", 400),
    ("invalid.exe", "application/octet-stream", b"x", 415),
    ("large.txt", "text/plain", b"x" * (MAX_DOCUMENT_BYTES + 1), 413),
    ("blank.txt", "text/plain", b" ", 422),
], ids=["empty", "bad-pdf", "unsupported", "oversize", "blank"])
def test_invalid_http_uploads_do_not_index(client, vector_store, filename, mime, data, status):
    response = upload(client, filename=filename, mime=mime, content=data)
    assert response.status_code == status
    assert vector_store._collection.count() == 0
    assert "code" in response.json()


def test_invalid_scope(client):
    assert upload(client, user_id=0).status_code == 422
    assert client.delete("/documents/10?userId=0", headers=HEADERS).status_code == 422
