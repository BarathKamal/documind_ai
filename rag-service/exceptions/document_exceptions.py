"""Domain exceptions for validation, extraction and RAG dependency failures.

Each exception has a safe public message and a stable HTTP status/code. Raw
document data or external service error details are never part of this contract.
"""


class DocumentError(Exception):
    def __init__(self, status: int, code: str, message: str):
        super().__init__(message)
        self.status = status
        self.code = code
        self.message = message


class DependencyUnavailable(DocumentError):
    def __init__(self):
        super().__init__(503, "RAG_UNAVAILABLE", "A document indexing dependency is unavailable.")
