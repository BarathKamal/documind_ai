"""Safe domain exception for model-provider and structured-answer failures."""


class AnswerGenerationError(RuntimeError):
    """Raised when the Answer Agent cannot produce a valid structured result."""


class QueryDeadlineExceeded(AnswerGenerationError):
    """The bounded provider or query deadline expired."""

