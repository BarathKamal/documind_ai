"""Verify deterministic IDs, source metadata and tokenizer-bounded chunk overlap."""

from knowledge_base.chunking import chunk_document, token_count, token_windows
from schemas.internal.document_chunk import SourcePage


def test_stable_ids_page_and_owner_metadata(embeddings):
    pages = [SourcePage(text="one two three four five six seven eight nine", page=2), SourcePage(text="different page", page=3)]
    arguments = (pages, embeddings.tokenizer, 4, 1, 11, 22, "policy.pdf", "pdf", embeddings.model_name)
    chunks = chunk_document(*arguments)
    assert chunks == chunk_document(*arguments)
    assert all(chunk.user_id == 11 and chunk.document_id == 22 for chunk in chunks)
    assert chunks[0].id == "u11-d22-c0001"
    assert chunks[-1].page == 3
    assert all(token_count(chunk.text, embeddings.tokenizer) <= 4 for chunk in chunks)
    assert chunks[0].metadata()["filename"] == "policy.pdf"


def test_token_windows_retain_overlap_and_source_text(embeddings):
    windows = token_windows("one two three four five six seven", embeddings.tokenizer, 4, 1)
    assert windows == ["one two three four", "four five six seven"]
