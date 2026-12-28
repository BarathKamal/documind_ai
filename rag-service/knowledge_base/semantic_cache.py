"""Optional semantic cache of evidence IDs in a separate ChromaDB collection.

Entries are scoped by owner, effective allowed documents, corpus revision, embedding
model and retrieval policy. The current query re-scores live evidence before reuse.
"""
import hashlib
import json
import time
from math import isfinite
from uuid import uuid4

from guardrails.retrieval_guardrail import normalize_score
from schemas.internal.cache import CacheEntry, CachePolicy
from schemas.internal.retrieval import RetrievalPolicy, RetrievalScope


def _digest(value) -> str:
    return hashlib.sha256(json.dumps(value, separators=(",", ":"), sort_keys=True).encode()).hexdigest()


class SemanticCache:
    def __init__(self, client, collection_name: str, embedding_model: str,
                 embedding_dimension: int, policy: CachePolicy = CachePolicy(), clock=time.time):
        self.embedding_model = embedding_model
        self.embedding_dimension = embedding_dimension
        self.policy = policy
        self._clock = clock
        metadata = {"hnsw:space": "cosine", "embedding_model": embedding_model,
                    "embedding_dimension": embedding_dimension, "cache_version": 1}
        self._collection = client.get_or_create_collection(
            collection_name, metadata=metadata, embedding_function=None)
        if any((self._collection.metadata or {}).get(key) != value for key, value in metadata.items()):
            raise ValueError("Incompatible retrieval cache collection.")

    def _scope_metadata(self, scope: RetrievalScope, revision: str,
                        retrieval_policy: RetrievalPolicy) -> dict:
        return {"user_id": scope.user_id,
                "scope_key": _digest(scope.document_ids),
                "corpus_revision": revision,
                "policy_key": _digest([self.embedding_model, self.embedding_dimension,
                                       retrieval_policy.model_dump()])}

    def lookup(self, scope: RetrievalScope, revision: str, retrieval_policy: RetrievalPolicy,
               embedding: list[float]) -> CacheEntry | None:
        metadata = self._scope_metadata(scope, revision, retrieval_policy)
        now = self._clock()
        where = {"$and": [{key: {"$eq": value}} for key, value in metadata.items()]
                          + [{"expires_at": {"$gt": now}}]}
        try:
            result = self._collection.query(query_embeddings=[embedding], n_results=1, where=where,
                                            include=["metadatas", "distances"])
            if not result["ids"][0]:
                return None
            match = result["metadatas"][0][0]
            if (type(match.get("user_id")) is not int
                    or any(match.get(key) != value for key, value in metadata.items())
                    or normalize_score(result["distances"][0][0]) < self.policy.similarity_threshold):
                return None
            entry = CacheEntry(chunk_ids=json.loads(match["chunk_ids"]), expires_at=match["expires_at"])
            if (not isfinite(entry.expires_at) or entry.expires_at <= now
                    or len(set(entry.chunk_ids)) != len(entry.chunk_ids)):
                return None
            return entry
        except Exception:
            # Cache failures are misses. Live scoped retrieval is always available as the fallback.
            return None

    def remember(self, scope: RetrievalScope, revision: str, retrieval_policy: RetrievalPolicy,
                 embedding: list[float], chunk_ids: tuple[str, ...]) -> None:
        if not chunk_ids:
            return
        now = self._clock()
        metadata = self._scope_metadata(scope, revision, retrieval_policy)
        try:
            entry = CacheEntry(chunk_ids=chunk_ids, expires_at=now + self.policy.ttl_seconds)
            # Remove expired entries and obsolete revisions of this user's exact scope.
            self._collection.delete(where={"$and": [
                {"user_id": {"$eq": scope.user_id}},
                {"$or": [{"expires_at": {"$lte": now}},
                         {"$and": [{"scope_key": {"$eq": metadata["scope_key"]}},
                                   {"corpus_revision": {"$ne": revision}}]}]},
            ]})
            self._collection.upsert(ids=[uuid4().hex], embeddings=[embedding],
                                    metadatas=[{**metadata, "expires_at": entry.expires_at,
                                                "chunk_ids": json.dumps(entry.chunk_ids)}])
        except Exception:
            # Never make retrieval depend on an optional cache write.
            return
