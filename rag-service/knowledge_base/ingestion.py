"""Coordinate transformation of validated original bytes into chunks and embeddings."""

from exceptions.document_exceptions import DocumentError
from knowledge_base.chunking import chunk_document
from knowledge_base.document_loader import load_document
from schemas.internal.document_chunk import DocumentChunk
from utils.validators import validate_file


def prepare_document(data: bytes, filename: str, content_type: str | None, user_id: int,
                     document_id: int, embeddings, chunk_size: int, overlap: int) -> tuple[list[DocumentChunk], list[list[float]]]:
    """Validate, extract, split and embed a document without mutating the vector database."""
    name, extension = validate_file(filename, content_type, data)
    pages = load_document(data, extension)
    chunks = chunk_document(pages, embeddings.tokenizer, chunk_size, overlap,
                            user_id, document_id, name, extension, embeddings.model_name)
    if not chunks:
        raise DocumentError(422, "UNEXTRACTABLE_TEXT", "The document contains no extractable text chunks.")

    # Prepare all vectors before replacing any previously persisted document scope.
    vectors = embeddings.embed_texts([chunk.text for chunk in chunks])
    return chunks, vectors
