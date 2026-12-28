"""Split extracted pages with LangChain and token-aware limits.

Use the embedding model's tokenizer to target approximately 500 tokens with 50
overlapping tokens, while retaining page metadata and original text for citations.
"""

from langchain_text_splitters import RecursiveCharacterTextSplitter

from schemas.internal.document_chunk import DocumentChunk, SourcePage


def token_count(text: str, tokenizer) -> int:
    # Special tokens are added by the embedding model and are not counted as document text.
    return len(tokenizer.encode(text, add_special_tokens=False, verbose=False))


def token_windows(text: str, tokenizer, max_tokens: int, overlap: int = 0) -> list[str]:
    """Split text by tokenizer offsets while retaining the exact source characters."""
    if max_tokens < 1 or not 0 <= overlap < max_tokens:
        raise ValueError("Token window size must be positive and overlap must be smaller than the window.")
    offsets = tokenizer(text, add_special_tokens=False, return_offsets_mapping=True,
                        truncation=False, verbose=False)["offset_mapping"]
    windows = []
    start = 0
    while start < len(offsets):
        end = min(start + max_tokens, len(offsets))
        # A subword at a new boundary may retokenize differently; keep every window within budget.
        piece = text[offsets[start][0]:offsets[end - 1][1]]
        while end > start + 1 and token_count(piece, tokenizer) > max_tokens:
            end -= 1
            piece = text[offsets[start][0]:offsets[end - 1][1]]
        if token_count(piece, tokenizer) > max_tokens:
            raise ValueError("Could not split text within the token limit.")
        if piece.strip():
            windows.append(piece)
        if end == len(offsets):
            break
        start = max(start + 1, end - overlap)
    return windows


def chunk_document(pages: list[SourcePage], tokenizer, chunk_size: int, overlap: int,
                   user_id: int, document_id: int, filename: str, source_type: str,
                   embedding_model: str) -> list[DocumentChunk]:
    """Create stable owner/document chunks while preserving individual PDF pages."""
    if chunk_size < 1 or not 0 <= overlap < chunk_size:
        raise ValueError("Chunk size must be positive and overlap must be smaller than the chunk size.")
    splitter = RecursiveCharacterTextSplitter(
        chunk_size=chunk_size, chunk_overlap=overlap,
        length_function=lambda text: token_count(text, tokenizer),
    )
    chunks = []
    for page in pages:
        for text in splitter.split_text(page.text):
            # Recursive separators are preferred; exact token windows enforce the hard limit.
            parts = [text] if token_count(text, tokenizer) <= chunk_size else token_windows(text, tokenizer, chunk_size, overlap)
            for part in parts:
                if not part.strip() or token_count(part, tokenizer) == 0:
                    continue
                index = len(chunks)
                chunks.append(DocumentChunk(
                    id=f"u{user_id}-d{document_id}-c{index + 1:04d}", text=part,
                    user_id=user_id, document_id=document_id, filename=filename, page=page.page,
                    chunk_index=index, source_type=source_type, embedding_model=embedding_model,
                ))
    return chunks
