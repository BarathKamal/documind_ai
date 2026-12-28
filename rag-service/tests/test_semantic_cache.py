"""Real Chroma semantic cache: scoped reuse, live relevance, expiry and invalidation."""
from unittest.mock import patch

import pytest

from knowledge_base.retriever import Retriever
from knowledge_base.semantic_cache import SemanticCache
from schemas.internal.cache import CachePolicy
from schemas.internal.retrieval import RetrievalPolicy, RetrievalScope
from test_retrieval import seed, vector


@pytest.fixture
def cached(embeddings, vector_store):
    clock = [1000.0]
    cache = SemanticCache(vector_store._client, "documind_retrieval_cache_v1",
                          embeddings.model_name, embeddings.dimension,
                          CachePolicy(ttl_seconds=10), clock=lambda: clock[0])
    policy = RetrievalPolicy(top_k=2, min_score=0.5)
    return Retriever(embeddings, vector_store, policy, cache), cache, policy, clock


def test_semantic_hit_rechecks_live_evidence(embeddings, vector_store, cached):
    retriever, cache, _, _ = cached
    seed(vector_store, 1, 10, [("leave policy", vector())])
    scope = RetrievalScope(user_id=1, allowed_document_ids=(10,))
    with patch.object(vector_store, "search", wraps=vector_store.search) as search, \
         patch.object(embeddings, "embed_texts", side_effect=[[vector()], [vector(0.999, 0.0447)]]):
        assert retriever.search("annual leave", scope)[0].text == "leave policy"
        second = retriever.search("yearly vacation", scope)
        assert second[0].text == "leave policy"
        assert second[0].score == pytest.approx(0.999, abs=0.001)
        assert search.call_count == 1
    row = cache._collection.get(include=["documents", "metadatas"])
    assert row["documents"] == [None]
    assert "annual leave" not in str(row["metadatas"])


def test_cache_separates_owners_and_effective_documents(embeddings, vector_store, cached):
    retriever, _, _, _ = cached
    seed(vector_store, 1, 10, [("owner one", vector())])
    seed(vector_store, 1, 11, [("second document", vector())])
    seed(vector_store, 2, 10, [("owner two", vector())])
    one = RetrievalScope(user_id=1, allowed_document_ids=(10,))
    two = RetrievalScope(user_id=2, allowed_document_ids=(10,))
    both = RetrievalScope(user_id=1, allowed_document_ids=(10, 11))
    with patch.object(vector_store, "search", wraps=vector_store.search) as search:
        assert retriever.search("same question", one)[0].text == "owner one"
        assert retriever.search("same question", two)[0].text == "owner two"
        assert {item.text for item in retriever.search("same question", both)} == {"owner one", "second document"}
        assert search.call_count == 3
        assert retriever.search("same question", one)[0].text == "owner one"
        assert search.call_count == 3


def test_expiry_reindex_delete_and_legacy_rows(embeddings, vector_store, cached):
    retriever, cache, _, clock = cached
    scope = RetrievalScope(user_id=1, allowed_document_ids=(10,))
    seed(vector_store, 1, 10, [("original policy", vector())])
    with patch.object(vector_store, "search", wraps=vector_store.search) as search:
        assert retriever.search("policy", scope)[0].text == "original policy"
        clock[0] += 11
        assert retriever.search("policy", scope)[0].text == "original policy"
        assert search.call_count == 2
        seed(vector_store, 1, 10, [("revised policy", vector())])
        assert retriever.search("policy", scope)[0].text == "revised policy"
        assert search.call_count == 3
        vector_store.delete(1, 10)
        assert retriever.search("policy", scope) == ()
        assert search.call_count == 4
        # Simulate data indexed by the Phase 5 version before index revisions existed.
        seed(vector_store, 1, 10, [("legacy policy", vector())])
        row = vector_store._collection.get(include=["metadatas"])
        stripped = {key: value for key, value in row["metadatas"][0].items() if key != "index_revision"}
        vector_store._collection.delete(ids=row["ids"])
        vector_store._collection.upsert(ids=row["ids"], metadatas=[stripped],
                                        documents=["legacy policy"], embeddings=[vector()])
        assert retriever.search("policy", scope)[0].text == "legacy policy"
        assert retriever.search("policy", scope)[0].text == "legacy policy"
        assert search.call_count == 6
    assert cache._collection.count() >= 1


def test_cache_miss_when_relevance_changes_or_cache_unavailable(embeddings, vector_store, cached):
    retriever, cache, _, _ = cached
    scope = RetrievalScope(user_id=1, allowed_document_ids=(10,))
    seed(vector_store, 1, 10, [("policy", vector())])
    assert retriever.search("policy", scope)
    with patch.object(cache._collection, "query", side_effect=RuntimeError("unavailable")), \
         patch.object(vector_store, "search", wraps=vector_store.search) as search:
        assert retriever.search("policy", scope)
        assert search.call_count == 1
    with patch.object(embeddings, "embed_texts", return_value=[vector(0, 1)]):
        assert retriever.search("unrelated", scope) == ()


def test_near_query_reranks_live_cached_evidence_then_searches_if_below_threshold(embeddings, vector_store, cached):
    retriever, _, _, _ = cached
    scope = RetrievalScope(user_id=1, allowed_document_ids=(10,))
    seed(vector_store, 1, 10, [("first", vector(0.51, 0.860174)),
                               ("second", vector(0.49, -0.871722))])
    with patch.object(embeddings, "embed_texts", side_effect=[[vector()], [vector(0.994987, -0.1)]]), \
         patch.object(vector_store, "search", wraps=vector_store.search) as search:
        assert [item.text for item in retriever.search("first phrasing", scope)] == ["first"]
        # Query similarity is high enough for a cache hit, but the old candidate no longer qualifies.
        assert [item.text for item in retriever.search("second phrasing", scope)] == ["second"]
        assert search.call_count == 2


def test_cache_policy_is_part_of_lookup_scope(embeddings, vector_store, cached):
    retriever, cache, _, _ = cached
    scope = RetrievalScope(user_id=1, allowed_document_ids=(10,))
    seed(vector_store, 1, 10, [("relevant", vector()), ("weak", vector(0.4, 0.916515))])
    assert len(retriever.search("policy", scope)) == 1
    changed = Retriever(embeddings, vector_store, RetrievalPolicy(top_k=2, min_score=0.3), cache)
    with patch.object(vector_store, "search", wraps=vector_store.search) as search:
        assert len(changed.search("policy", scope)) == 2
        assert search.call_count == 1
