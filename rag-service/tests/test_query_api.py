"""Exercise query and health HTTP contracts, authentication and error mapping."""

from fastapi.testclient import TestClient

from agents.state import ChatHistoryMessage
from app.dependencies import get_query_service
from app.main import app
from exceptions.document_exceptions import DependencyUnavailable
from schemas.internal.answer import AnswerResult
from schemas.internal.citation import Citation


class FakeQueryService:
    """Record query arguments and return a deterministic structured answer."""

    def __init__(self, result: AnswerResult) -> None:
        """Store a fixed result for the endpoint test."""
        self.result = result
        self.calls = []

    def query(self, question, scope, history):
        """Record the validated arguments and return the configured answer."""
        self.calls.append((question, scope, history))
        return self.result


def client_with_query(service: FakeQueryService) -> TestClient:
    """Return a client whose query boundary is replaced with a deterministic fake."""
    app.dependency_overrides[get_query_service] = lambda: service
    return TestClient(app)


def test_query_returns_contract_fields_and_passes_trusted_scope() -> None:
    """Serialize source aliases and preserve trusted scope and history for QueryService."""
    citation = Citation(document_id=12, document="policy.pdf", page=2,
                        chunk_id="u7-d12-c0001", score=0.9)
    service = FakeQueryService(AnswerResult(answer="Twenty-four days.", sources=(citation,),
                                            grounded=True, blocked=False))
    try:
        response = client_with_query(service).post(
            "/query",
            headers={"X-Service-Token": "internal-test-token"},
            json={"userId": 7, "allowedDocumentIds": [12, 13], "documentId": 12,
                  "question": "How much leave?", "chatHistory": [{"role": "USER", "content": "Hello"}]},
        )
    finally:
        app.dependency_overrides.clear()

    assert response.status_code == 200
    assert response.json() == {
        "answer": "Twenty-four days.",
        "sources": [{"documentId": 12, "document": "policy.pdf", "page": 2,
                     "chunkId": "u7-d12-c0001", "score": 0.9}],
        "grounded": True,
        "blocked": False,
        "reason": None,
    }
    question, scope, history = service.calls[0]
    assert question == "How much leave?"
    assert scope.user_id == 7
    assert scope.document_ids == (12,)
    assert history == (ChatHistoryMessage(role="USER", content="Hello"),)


def test_query_rejects_invalid_scope_and_question() -> None:
    """Reject an out-of-scope document and empty question before service invocation."""
    service = FakeQueryService(AnswerResult(answer="unused", grounded=False, blocked=False))
    client = client_with_query(service)
    headers = {"X-Service-Token": "internal-test-token"}
    try:
        out_of_scope = client.post("/query", headers=headers,
                                   json={"userId": 7, "allowedDocumentIds": [12], "documentId": 13,
                                         "question": "Question?"})
        empty_question = client.post("/query", headers=headers,
                                     json={"userId": 7, "allowedDocumentIds": [], "question": "  "})
    finally:
        app.dependency_overrides.clear()

    assert out_of_scope.status_code == 422
    assert empty_question.status_code == 422
    assert service.calls == []


def test_query_requires_service_token() -> None:
    """Reject missing or incorrect internal service credentials."""
    service = FakeQueryService(AnswerResult(answer="unused", grounded=False, blocked=False))
    client = client_with_query(service)
    try:
        missing = client.post("/query", json={"userId": 7, "allowedDocumentIds": [], "question": "Question?"})
        invalid = client.post("/query", headers={"X-Service-Token": "wrong"},
                              json={"userId": 7, "allowedDocumentIds": [], "question": "Question?"})
    finally:
        app.dependency_overrides.clear()

    assert missing.status_code == 401
    assert invalid.status_code == 401
    assert service.calls == []


def test_health_reports_ready_dependencies(monkeypatch) -> None:
    """Return the agreed readiness values after Chroma health succeeds."""
    class FakeEmbeddings:
        dimension = 384

    class FakeVectorStore:
        def check_health(self):
            """Stand in for a successful Chroma health check."""
            return None

    monkeypatch.setattr("routers.health.get_storage_components", lambda: (FakeEmbeddings(), FakeVectorStore()))
    response = TestClient(app).get("/health", headers={"X-Service-Token": "internal-test-token"})

    assert response.status_code == 200
    assert response.json() == {"status": "UP", "vectorStore": "UP", "embeddingModel": "READY"}


def test_health_requires_service_token() -> None:
    """Protect health readiness details behind the same internal token as query."""
    response = TestClient(app).get("/health")

    assert response.status_code == 401


def test_health_maps_dependency_failure_to_safe_unavailable(monkeypatch) -> None:
    """Hide underlying Chroma connection details from health clients."""
    monkeypatch.setattr("routers.health.get_storage_components",
                        lambda: (_ for _ in ()).throw(DependencyUnavailable()))
    response = TestClient(app).get("/health", headers={"X-Service-Token": "internal-test-token"})

    assert response.status_code == 503
    assert response.json() == {"code": "RAG_UNAVAILABLE", "message": "A document indexing dependency is unavailable."}
