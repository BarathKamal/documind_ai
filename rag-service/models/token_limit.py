"""Bound the shared query deadline and model input size."""
from contextlib import contextmanager
from contextvars import ContextVar
from functools import lru_cache
from time import monotonic

from exceptions.llm_exceptions import QueryDeadlineExceeded

_deadline: ContextVar[float | None] = ContextVar("query_deadline", default=None)


@contextmanager
def query_deadline(seconds: float):
    token = _deadline.set(monotonic() + seconds)
    try:
        yield
    finally:
        _deadline.reset(token)


def remaining_seconds(maximum: float) -> float:
    deadline = _deadline.get()
    remaining = maximum if deadline is None else min(maximum, deadline - monotonic())
    if remaining <= 0:
        raise QueryDeadlineExceeded("The model request deadline was exceeded.")
    return remaining


@lru_cache(maxsize=8)
def _encoding(model_name: str):
    import tiktoken

    try:
        return tiktoken.encoding_for_model(model_name)
    except KeyError:
        return tiktoken.get_encoding("o200k_base")


def fits_context(messages, model_name: str, limit: int) -> bool:
    """Estimate chat input tokens with conservative message and schema overhead."""
    encoding = _encoding(model_name)
    return 512 + sum(8 + len(encoding.encode(str(message.content), disallowed_special=()))
                     for message in messages) <= limit
