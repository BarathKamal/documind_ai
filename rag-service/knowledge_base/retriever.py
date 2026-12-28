"""Scope-bound Chroma similarity search, relevance ranking and cache reuse."""
import hashlib
import json
from math import isfinite, sqrt

from exceptions.document_exceptions import DependencyUnavailable
from exceptions.retrieval_exceptions import RetrievalIntegrityError, RetrievalUnavailable
from guardrails.retrieval_guardrail import normalize_score, validate_evidence
from knowledge_base.semantic_cache import SemanticCache
from knowledge_base.vector_store import ChromaVectorStore
from schemas.internal.retrieval import IndexedDocument, RetrievalPolicy, RetrievalScope, RetrievedChunk


def _rank(chunks: list[RetrievedChunk], policy: RetrievalPolicy) -> tuple[RetrievedChunk, ...]:
    ordered = sorted(chunks, key=lambda item: (-item.score, item.chunk_id))
    return tuple(item for item in ordered if item.score >= policy.min_score)[:policy.top_k]


class Retriever:
    def __init__(self, embeddings, vector_store: ChromaVectorStore,
                 policy: RetrievalPolicy = RetrievalPolicy(), cache: SemanticCache | None = None):
        if (embeddings.model_name != vector_store.embedding_model
                or embeddings.dimension != vector_store.embedding_dimension):
            raise ValueError("Retrieval and ingestion must use the same embedding model.")
        if cache is not None and (cache.embedding_model != embeddings.model_name
                                  or cache.embedding_dimension != embeddings.dimension):
            raise ValueError("Cache and retrieval must use the same embedding model.")
        self._embeddings = embeddings
        self._store = vector_store
        self._policy = policy
        self._cache = cache

    def _embed(self, query: str) -> list[float]:
        try:
            vector, = self._embeddings.embed_texts([query])
            if (len(vector) != self._store.embedding_dimension
                    or not all(isfinite(number) for number in vector)
                    or not any(vector)):
                raise ValueError("Invalid query vector.")
            return vector
        except (DependencyUnavailable, ValueError, TypeError) as error:
            raise RetrievalUnavailable() from error

    def _snapshot(self, scope: RetrievalScope) -> tuple[tuple[IndexedDocument, ...], str | None]:
        """Read only authorized metadata, and fingerprint all indexed chunk revisions."""
        result = self._store.read_metadata(scope)
        documents = {}
        revisions = []
        cacheable = True
        try:
            for chunk_id, metadata in zip(result["ids"], result["metadatas"], strict=True):
                # Metadata-only validation uses the same provenance rules as evidence retrieval.
                checked = validate_evidence(chunk_id, "metadata check", metadata, 1.0,
                                            scope, self._store.embedding_model)
                existing = documents.setdefault(checked.document_id, checked.filename)
                if existing != checked.filename:
                    raise RetrievalIntegrityError()
                revision = metadata.get("index_revision")
                if not isinstance(revision, str) or not revision:
                    cacheable = False  # Pre-Phase-7 documents can be searched, but cannot be safely cached.
                revisions.append((checked.chunk_id, revision))
        except (KeyError, TypeError, ValueError) as error:
            raise RetrievalIntegrityError() from error
        ordered = tuple(IndexedDocument(document_id=doc_id, filename=filename)
                        for doc_id, filename in sorted(documents.items()))
        fingerprint = hashlib.sha256(json.dumps(sorted(revisions), separators=(",", ":")).encode()).hexdigest()
        return ordered, fingerprint if cacheable else None

    def list_documents(self, scope: RetrievalScope) -> tuple[IndexedDocument, ...]:
        if not scope.document_ids:
            return ()
        with self._store.read_scope(scope):
            return self._snapshot(scope)[0]

    def search(self, query: str, scope: RetrievalScope) -> tuple[RetrievedChunk, ...]:
        if not scope.document_ids:
            return ()
        vector = self._embed(query)
        with self._store.read_scope(scope):
            revision = self._snapshot(scope)[1] if self._cache is not None else None
            if revision is not None:
                entry = self._cache.lookup(scope, revision, self._policy, vector)
                if entry is not None:
                    cached = self._read_cached(entry.chunk_ids, vector, scope)
                    if cached and self._snapshot(scope)[1] == revision:
                        return cached
            result = self._store.search(scope, vector, self._policy.top_k)
            try:
                evidence = [
                    validate_evidence(chunk_id, text, metadata, normalize_score(distance),
                                      scope, self._store.embedding_model)
                    for chunk_id, text, metadata, distance in zip(
                        result["ids"][0], result["documents"][0], result["metadatas"][0],
                        result["distances"][0], strict=True)
                ]
            except (KeyError, TypeError, ValueError, IndexError) as error:
                raise RetrievalIntegrityError() from error
            ranked = _rank(evidence, self._policy)
            if revision is not None and ranked and self._snapshot(scope)[1] == revision:
                self._cache.remember(scope, revision, self._policy, vector, tuple(item.chunk_id for item in ranked))
            return ranked

    def _read_cached(self, chunk_ids: tuple[str, ...], vector: list[float],
                     scope: RetrievalScope) -> tuple[RetrievedChunk, ...]:
        # Chroma applies the trusted scope again even when the cached IDs are supplied.
        rows = self._store.read_chunks(scope, chunk_ids)
        try:
            if set(rows["ids"]) != set(chunk_ids) or len(rows["ids"]) != len(chunk_ids):
                return ()
            evidence = []
            for chunk_id, text, metadata, stored in zip(rows["ids"], rows["documents"], rows["metadatas"],
                                                       rows["embeddings"], strict=True):
                if len(stored) != len(vector):
                    return ()
                norm = sqrt(sum(value * value for value in stored) * sum(value * value for value in vector))
                if not isfinite(norm) or norm == 0:
                    return ()
                similarity = sum(left * right for left, right in zip(stored, vector, strict=True)) / norm
                score = normalize_score(1.0 - float(similarity))
                evidence.append(validate_evidence(chunk_id, text, metadata, score, scope, self._store.embedding_model))
            ranked = _rank(evidence, self._policy)
            # If any previously relevant candidate falls below the threshold, perform a fresh search.
            return ranked if len(ranked) == len(chunk_ids) else ()
        except (KeyError, TypeError, ValueError, RetrievalIntegrityError):
            return ()
