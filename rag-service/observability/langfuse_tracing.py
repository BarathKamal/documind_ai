"""Optional Langfuse spans without document, prompt, answer, or credential content."""
from contextlib import contextmanager
from functools import lru_cache
import logging
import os

_logger = logging.getLogger(__name__)


@lru_cache(maxsize=1)
def _client():
    """Use Langfuse only when both project credentials are configured."""
    if not (os.getenv("LANGFUSE_PUBLIC_KEY") and os.getenv("LANGFUSE_SECRET_KEY")):
        return None
    try:
        from langfuse import get_client
        return get_client()
    except Exception as error:
        _logger.warning("Langfuse initialization failed: %s", type(error).__name__)
        return None


@contextmanager
def trace_step(name: str):
    """Record step timing without exporting arguments, results, or exception text."""
    client = _client()
    if client is None:
        yield
        return
    kind = "retriever" if name == "query.retrieve" else "generation" if name.startswith("model.") else "span"
    try:
        manager = client.start_as_current_observation(as_type=kind, name=name)
        observation = manager.__enter__()
    except Exception as error:
        _logger.warning("Langfuse span creation failed: %s", type(error).__name__)
        yield
        return
    try:
        yield
    except BaseException:
        try:
            observation.update(level="ERROR", status_message="Operation failed")
        except Exception:
            pass
        raise
    finally:
        # Do not forward the exception to the SDK: its message may contain user content.
        try:
            manager.__exit__(None, None, None)
        except Exception as error:
            _logger.warning("Langfuse span completion failed: %s", type(error).__name__)
