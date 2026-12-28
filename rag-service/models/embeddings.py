"""Generate normalized Sentence Transformers embeddings locally on the CPU.

MiniLM supports a shorter input window than the specified 500-token document
chunks. Embed subwindows within its real token budget and pool them into one
normalized vector per persisted chunk, so trailing text is not silently truncated.
"""

import numpy as np
from sentence_transformers import SentenceTransformer

from exceptions.document_exceptions import DependencyUnavailable
from knowledge_base.chunking import token_windows


class SentenceTransformerEmbeddings:
    """Reuse the configured model for documents and later query retrieval."""

    def __init__(self, model_name: str = "sentence-transformers/all-MiniLM-L6-v2", device: str = "cpu"):
        self.model_name = model_name
        try:
            self._model = SentenceTransformer(model_name, device=device)
            self.tokenizer = self._model.tokenizer
            # Account for the model's automatic start/end special tokens.
            self.max_tokens = self._model.max_seq_length - self.tokenizer.num_special_tokens_to_add(pair=False)
            self.dimension = self._model.get_sentence_embedding_dimension()
            if not self.dimension or self.max_tokens < 1:
                raise ValueError("Embedding model configuration is invalid.")
        except Exception as error:
            raise DependencyUnavailable() from error

    def embed_texts(self, texts: list[str]) -> list[list[float]]:
        """Return one normalized floating-point vector for each input text."""
        if not texts:
            return []
        try:
            # Collect windows and their parent indices so all windows can be encoded in batches.
            windows = []
            parent_indices = []
            for index, text in enumerate(texts):
                parts = token_windows(text, self.tokenizer, self.max_tokens)
                if not parts:
                    raise ValueError("Cannot embed empty text.")
                windows.extend(parts)
                parent_indices.extend([index] * len(parts))

            vectors = self._model.encode(windows, batch_size=32, convert_to_numpy=True,
                                         normalize_embeddings=True, show_progress_bar=False)
            pooled = np.zeros((len(texts), self.dimension), dtype=np.float32)
            for index, vector in zip(parent_indices, vectors, strict=True):
                pooled[index] += vector

            # Normalized mean pooling produces a comparable vector even for multi-window chunks.
            norms = np.linalg.norm(pooled, axis=1, keepdims=True)
            if not np.all(np.isfinite(pooled)) or np.any(norms == 0):
                raise ValueError("Invalid embedding output.")
            return (pooled / norms).tolist()
        except DependencyUnavailable:
            raise
        except Exception as error:
            raise DependencyUnavailable() from error
