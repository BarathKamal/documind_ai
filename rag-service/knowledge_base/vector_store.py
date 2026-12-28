"""Persist document vectors in the private ChromaDB collection.

The store always scopes mutations to both trusted user and document identifiers,
uses stable chunk IDs, prevents duplicate concurrent mutations and removes partial
writes if indexing fails. No OpenAI embedding call is required.
"""

from contextlib import ExitStack, contextmanager
from math import isfinite
from threading import RLock
from uuid import uuid4

import chromadb
from chromadb.config import Settings as ChromaSettings

from exceptions.document_exceptions import DependencyUnavailable
from schemas.internal.document_chunk import DocumentChunk
from schemas.internal.retrieval import RetrievalScope
from exceptions.retrieval_exceptions import RetrievalUnavailable


class ChromaVectorStore:
    def __init__(self, client, collection_name: str, embedding_model: str, embedding_dimension: int = 384):
        if embedding_dimension < 1:
            raise ValueError("Embedding dimension must be positive.")
        self._client = client
        self.embedding_model = embedding_model
        self.embedding_dimension = embedding_dimension
        # Create one cosine-distance collection for this versioned embedding model.
        try:
            self._collection = client.get_or_create_collection(
                collection_name, metadata={"hnsw:space": "cosine", "embedding_model": embedding_model,
                                           "embedding_dimension": embedding_dimension},
                embedding_function=None,
            )
            metadata = self._collection.metadata or {}
            if (metadata.get("embedding_model") != embedding_model
                    or metadata.get("embedding_dimension", embedding_dimension) != embedding_dimension
                    or metadata.get("hnsw:space", "cosine") != "cosine"):
                raise ValueError("The existing collection uses incompatible embedding settings.")
        except Exception as error:
            raise DependencyUnavailable() from error

        # Fixed striped locks avoid an unbounded lock dictionary while serializing one scope.
        self._locks = [RLock() for _ in range(64)]

    @classmethod
    def connect(cls, host: str, port: int, collection_name: str, embedding_model: str,
                embedding_dimension: int = 384) -> "ChromaVectorStore":
        """Connect to the private ChromaDB server using explicit configuration."""
        try:
            client = chromadb.HttpClient(host=host, port=port,
                                         settings=ChromaSettings(anonymized_telemetry=False))
            return cls(client, collection_name, embedding_model, embedding_dimension)
        except DependencyUnavailable:
            raise
        except Exception as error:
            raise DependencyUnavailable() from error

    def scope_lock(self, user_id: int, document_id: int):
        """Return the same synchronization lock for all mutations of one document."""
        return self._locks[hash((user_id, document_id)) % len(self._locks)]

    @staticmethod
    def scope_filter(user_id: int, document_id: int) -> dict:
        # Require both metadata values; never delete by document ID alone.
        if any(type(value) is not int or not 0 < value <= 9_223_372_036_854_775_807
               for value in (user_id, document_id)):
            raise ValueError("Document and user IDs must be positive signed BIGINTs.")
        return {"$and": [{"user_id": {"$eq": user_id}}, {"document_id": {"$eq": document_id}}]}

    @staticmethod
    def retrieval_filter(scope: RetrievalScope) -> dict:
        """Always apply owner and effective document scope before matching."""
        if not scope.document_ids:
            raise ValueError("An empty authorized scope must never be queried.")
        return {"$and": [{"user_id": {"$eq": scope.user_id}},
                         {"document_id": {"$in": list(scope.document_ids)}}]}

    @contextmanager
    def read_scope(self, scope: RetrievalScope):
        # Use the same striped locks as mutations; acquire in stable order.
        slots = sorted({hash((scope.user_id, doc_id)) % len(self._locks)
                        for doc_id in scope.document_ids})
        with ExitStack() as stack:
            for slot in slots:
                stack.enter_context(self._locks[slot])
            yield

    def search(self, scope: RetrievalScope, vector: list[float], top_k: int) -> dict:
        where = self.retrieval_filter(scope)
        try:
            return self._collection.query(query_embeddings=[vector], n_results=top_k, where=where,
                                          include=["documents", "metadatas", "distances"])
        except Exception as error:
            raise RetrievalUnavailable() from error

    def read_metadata(self, scope: RetrievalScope) -> dict:
        where = self.retrieval_filter(scope)
        try:
            return self._collection.get(where=where, include=["metadatas"])
        except Exception as error:
            raise RetrievalUnavailable() from error

    def read_chunks(self, scope: RetrievalScope, chunk_ids: tuple[str, ...]) -> dict:
        where = self.retrieval_filter(scope)
        try:
            return self._collection.get(ids=list(chunk_ids), where=where,
                                        include=["documents", "metadatas", "embeddings"])
        except Exception as error:
            raise RetrievalUnavailable() from error

    def replace(self, user_id: int, document_id: int, chunks: list[DocumentChunk], embeddings: list[list[float]]) -> None:
        """Replace one document's indexed chunks; clean partial writes on failure."""
        scope = self.scope_filter(user_id, document_id)
        if not chunks or len(chunks) != len(embeddings):
            raise ValueError("Chunks and embeddings must have the same nonzero count.")
        for index, chunk in enumerate(chunks):
            if (chunk.user_id != user_id or chunk.document_id != document_id
                    or chunk.chunk_index != index
                    or chunk.id != f"u{user_id}-d{document_id}-c{index + 1:04d}"
                    or chunk.embedding_model != self.embedding_model):
                raise ValueError("Chunk ID, scope and embedding model must match the requested document.")
        if any(len(vector) != self.embedding_dimension or not all(isfinite(value) for value in vector)
               for vector in embeddings):
            raise ValueError("Embedding vectors must be finite and match the collection dimension.")
        with self.scope_lock(user_id, document_id):
            try:
                # Clear old chunks in this scope before writing the replacement in bounded batches.
                self._collection.delete(where=scope)
                # A new revision invalidates retrieval cache entries even when stable IDs are reused.
                revision = uuid4().hex
                for start in range(0, len(chunks), 200):
                    batch = chunks[start:start + 200]
                    self._collection.upsert(ids=[chunk.id for chunk in batch],
                                            documents=[chunk.text for chunk in batch],
                                            metadatas=[{**chunk.metadata(), "index_revision": revision} for chunk in batch],
                                            embeddings=embeddings[start:start + 200])
            except Exception as error:
                # Attempt scoped cleanup even when indexing stops partway through a write.
                try:
                    self._collection.delete(where=scope)
                except Exception:
                    pass
                raise DependencyUnavailable() from error

    def delete(self, user_id: int, document_id: int) -> None:
        """Remove precisely this owner's document vectors, including on repeated calls."""
        scope = self.scope_filter(user_id, document_id)
        with self.scope_lock(user_id, document_id):
            try:
                self._collection.delete(where=scope)
            except Exception as error:
                raise DependencyUnavailable() from error

    def create_retrieval_cache(self, collection_name: str, policy):
        from knowledge_base.semantic_cache import SemanticCache

        return SemanticCache(self._client, collection_name, self.embedding_model,
                             self.embedding_dimension, policy)

    def check_health(self) -> None:
        """Verify the private server and this collection are reachable."""
        try:
            self._client.heartbeat()
            self._collection.count()
        except Exception as error:
            raise DependencyUnavailable() from error
