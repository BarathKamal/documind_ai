"""Safe domain failures for the future query router to translate."""
from exceptions.document_exceptions import DocumentError


class InvalidQuestion(DocumentError):
    def __init__(self):
        super().__init__(400, "INVALID_REQUEST", "Question must contain 1 to 1000 characters.")


class RetrievalUnavailable(DocumentError):
    def __init__(self):
        super().__init__(503, "RAG_UNAVAILABLE", "A document retrieval dependency is unavailable.")


class RetrievalIntegrityError(RetrievalUnavailable):
    """Fail closed when a vector result violates its trusted scope or metadata."""
