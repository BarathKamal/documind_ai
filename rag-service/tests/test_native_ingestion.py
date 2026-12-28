"""Optional real MiniLM plus HTTP ChromaDB ingestion test on an isolated local server.

Set DOCUMIND_RUN_NATIVE_TESTS=1. This test starts a private local Chroma server
with a temporary data directory and uses only synthetic test documents.
"""

import json
import os
from agents.retriever_agent import RetrieverAgent
from evaluation.evaluators import evaluate_retrieval
from pathlib import Path
import socket
import subprocess
import sys
import time

import numpy as np
import pytest

from exceptions.document_exceptions import DependencyUnavailable
from knowledge_base.vector_store import ChromaVectorStore
from knowledge_base.retriever import Retriever
from knowledge_base.semantic_cache import SemanticCache
from schemas.internal.retrieval import RetrievalScope
from models.embeddings import SentenceTransformerEmbeddings
from schemas.api.documents import DocumentScope
from schemas.api.ingestion import IngestionMetadata
from services.document_service import DocumentService
from services.ingestion_service import IngestionService
from workflows.ingestion_workflow import IngestionWorkflow

pytestmark = pytest.mark.skipif(
    os.getenv("DOCUMIND_RUN_NATIVE_TESTS") != "1",
    reason="requires a local MiniLM model and an isolated native ChromaDB server",
)


@pytest.fixture
def native_store(tmp_path):
    # Reserve an unused loopback port only for this temporary Chroma process.
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
    executable = Path(sys.executable).parent / ("chroma.exe" if os.name == "nt" else "chroma")
    flags = subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0
    with (tmp_path / "chroma.log").open("wb") as log:
        process = subprocess.Popen(
            [str(executable), "run", "--host", "127.0.0.1", "--port", str(port),
             "--path", str(tmp_path / "db")],
            stdout=log, stderr=subprocess.STDOUT, creationflags=flags,
        )
        try:
            for _ in range(60):
                if process.poll() is not None:
                    pytest.fail("The temporary ChromaDB server exited before becoming ready.")
                try:
                    store = ChromaVectorStore.connect(
                        "127.0.0.1", port, "documind_phase5_test",
                        "sentence-transformers/all-MiniLM-L6-v2",
                    )
                    store.check_health()
                    break
                except DependencyUnavailable:
                    time.sleep(0.5)
            else:
                pytest.fail("The temporary ChromaDB server did not become ready.")
            yield store
        finally:
            process.terminate()
            try:
                process.wait(timeout=15)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait(timeout=15)


def test_real_minilm_and_http_chroma_ingestion(native_store):
    model = SentenceTransformerEmbeddings()
    assert model.dimension == 384
    # A shared prefix exceeding the model's individual input window must not erase the tail.
    common = "annual leave " * 150
    vectors = np.asarray(model.embed_texts([common + "manager approval " * 100,
                                            common + "computer network " * 100]))
    assert vectors.shape == (2, 384)
    assert np.allclose(np.linalg.norm(vectors, axis=1), 1.0, atol=1e-5)
    assert not np.allclose(vectors[0], vectors[1])

    ingestion = IngestionService(IngestionWorkflow(model), native_store)
    policy = ("Employees receive annual leave. The policy requires manager approval. " * 90).encode()
    metadata = IngestionMetadata(userId=101, documentId=25, filename="policy.txt")
    result = ingestion.ingest(metadata, "text/plain", policy)
    rows = native_store._collection.get(include=["embeddings", "metadatas"])
    assert result.chunkCount > 1
    assert len(rows["ids"]) == result.chunkCount
    stored_vectors = np.asarray(rows["embeddings"])
    assert stored_vectors.shape == (result.chunkCount, 384)
    assert np.allclose(np.linalg.norm(stored_vectors, axis=1), 1.0, atol=1e-5)
    assert all(row["user_id"] == 101 and row["document_id"] == 25 for row in rows["metadatas"])
    cache = SemanticCache(native_store._client, "documind_native_retrieval_cache",
                          model.model_name, model.dimension)
    retriever = Retriever(model, native_store, cache=cache)
    scope = RetrievalScope(user_id=101, allowed_document_ids=(25,))
    relevant = retriever.search("The policy requires manager approval.", scope)
    assert relevant and all(item.document_id == 25 and item.user_id == 101 for item in relevant)
    assert retriever.search("The policy requires manager approval.", scope)[0].chunk_id == relevant[0].chunk_id
    assert cache._collection.count() > 0
    assert not retriever.search("The policy requires manager approval.",
                                RetrievalScope(user_id=102, allowed_document_ids=(25,)))
    ingestion.ingest(IngestionMetadata(userId=101, documentId=26, filename="network.txt"), "text/plain",
                     b"Rotate network passwords every ninety days. Computer accounts must follow this policy.")
    cases = json.loads((Path(__file__).resolve().parents[1] / "evaluation" / "test_cases.json").read_text())
    metrics = evaluate_retrieval(RetrieverAgent(retriever), cases)
    assert metrics["case_count"] == 5
    assert metrics["outcome_accuracy"] == 1
    assert metrics["hit_rate"] == 1
    assert metrics["mean_reciprocal_rank"] == 1
    DocumentService(native_store).delete(DocumentScope(userId=101, documentId=25))
    DocumentService(native_store).delete(DocumentScope(userId=101, documentId=26))
    assert native_store._collection.count() == 0
    assert not retriever.search("The policy requires manager approval.", scope)
