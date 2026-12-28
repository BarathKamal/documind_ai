"""Shared synthetic test fixtures for the RAG service; no actual user data is used."""

import os

import chromadb
import pytest
from chromadb.config import Settings as ChromaSettings
from tokenizers import Tokenizer
from tokenizers.models import WordLevel
from tokenizers.pre_tokenizers import Whitespace
from transformers import PreTrainedTokenizerFast

from knowledge_base.vector_store import ChromaVectorStore

os.environ.setdefault("DOCUMIND_RAG_SERVICE_TOKEN", "internal-test-token")

class TestEmbeddings:
    """Provide a lightweight deterministic tokenizer and vectors for isolated tests."""
    __test__ = False
    model_name = "sentence-transformers/all-MiniLM-L6-v2"
    dimension = 384

    def __init__(self):
        tokenizer = Tokenizer(WordLevel({"[UNK]": 0}, unk_token="[UNK]"))
        tokenizer.pre_tokenizer = Whitespace()
        self.tokenizer = PreTrainedTokenizerFast(tokenizer_object=tokenizer, unk_token="[UNK]")

    def embed_texts(self, texts: list[str]) -> list[list[float]]:
        # Keep tests deterministic; actual MiniLM output is verified in native integration.
        return [[1.0] + [0.0] * (self.dimension - 1) for _ in texts]


@pytest.fixture
def embeddings():
    return TestEmbeddings()


@pytest.fixture
def vector_store(tmp_path, embeddings):
    # Use a real Chroma persistent collection in an isolated temporary directory.
    client = chromadb.PersistentClient(path=str(tmp_path / "chroma"), settings=ChromaSettings(anonymized_telemetry=False))
    return ChromaVectorStore(client, "documind_chunks_v1", embeddings.model_name)
