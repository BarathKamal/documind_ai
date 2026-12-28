"""Test real persistent ChromaDB replacement, scoped deletion and partial-write cleanup."""

from unittest.mock import Mock

import pytest

from exceptions.document_exceptions import DependencyUnavailable
from schemas.internal.document_chunk import DocumentChunk


def chunk(user, document, index, model):
    return DocumentChunk(id=f"u{user}-d{document}-c{index + 1:04d}", text="synthetic policy",
                         user_id=user, document_id=document, filename="policy.txt", page=0,
                         chunk_index=index, source_type="txt", embedding_model=model)


def test_replace_and_delete_are_scoped_and_idempotent(vector_store, embeddings):
    model = embeddings.model_name
    vector_store.replace(1, 10, [chunk(1, 10, 0, model), chunk(1, 10, 1, model)], embeddings.embed_texts(["a", "b"]))
    vector_store.replace(2, 10, [chunk(2, 10, 0, model)], embeddings.embed_texts(["other"]))
    vector_store.replace(1, 11, [chunk(1, 11, 0, model)], embeddings.embed_texts(["other document"]))
    vector_store.replace(1, 10, [chunk(1, 10, 0, model)], embeddings.embed_texts(["replacement"]))
    assert vector_store._collection.count() == 3
    vector_store.delete(1, 10)
    vector_store.delete(1, 10)
    assert set(vector_store._collection.get()["ids"]) == {"u2-d10-c0001", "u1-d11-c0001"}


def test_rejects_wrong_scope_before_mutation(vector_store, embeddings):
    with pytest.raises(ValueError):
        vector_store.replace(1, 10, [chunk(2, 10, 0, embeddings.model_name)], embeddings.embed_texts(["wrong"]))
    assert vector_store._collection.count() == 0


def test_failed_write_cleans_only_requested_scope(vector_store, embeddings):
    # Force a write failure; initial deletion and cleanup must use the identical scope.
    collection = Mock()
    collection.upsert.side_effect = RuntimeError("private upstream error")
    vector_store._collection = collection
    with pytest.raises(DependencyUnavailable):
        vector_store.replace(1, 10, [chunk(1, 10, 0, embeddings.model_name)], embeddings.embed_texts(["a"]))
    expected = vector_store.scope_filter(1, 10)
    assert collection.delete.call_count == 2
    assert all(call.kwargs["where"] == expected for call in collection.delete.call_args_list)

def test_rejects_cross_scope_id_and_invalid_dimension_before_deleting(vector_store, embeddings):
    original = chunk(1, 10, 0, embeddings.model_name)
    vector_store.replace(1, 10, [original], embeddings.embed_texts(["original"]))
    forged = original.model_copy(update={"id": "u2-d10-c0001"})
    with pytest.raises(ValueError):
        vector_store.replace(1, 10, [forged], embeddings.embed_texts(["forged"]))
    with pytest.raises(ValueError):
        vector_store.replace(1, 10, [original], [[0.1]])
    assert vector_store._collection.get()["ids"] == ["u1-d10-c0001"]


def test_document_scope_requires_valid_ids(vector_store):
    with pytest.raises(ValueError):
        vector_store.delete(0, 1)
    with pytest.raises(ValueError):
        vector_store.delete(1, -1)
