"""Verify optional tracing and content-free span creation."""
import os
import sys
from contextlib import nullcontext
from types import SimpleNamespace
from unittest.mock import patch

from observability import langfuse_tracing


def test_tracing_is_disabled_without_credentials():
    with patch.dict(os.environ, {"LANGFUSE_PUBLIC_KEY": "", "LANGFUSE_SECRET_KEY": ""}):
        langfuse_tracing._client.cache_clear()
        with langfuse_tracing.trace_step("query.retrieve"):
            pass
        assert "langfuse" not in sys.modules or langfuse_tracing._client() is None
    langfuse_tracing._client.cache_clear()


def test_span_records_only_step_name():
    calls = []
    fake = SimpleNamespace(start_as_current_observation=lambda **kwargs: (calls.append(kwargs), nullcontext())[1])
    with patch.dict(os.environ, {"LANGFUSE_PUBLIC_KEY": "public-test", "LANGFUSE_SECRET_KEY": "secret-test"}), \
         patch.dict(sys.modules, {"langfuse": SimpleNamespace(get_client=lambda: fake)}):
        langfuse_tracing._client.cache_clear()
        with langfuse_tracing.trace_step("query.retrieve"):
            pass
    langfuse_tracing._client.cache_clear()
    assert calls == [{"as_type": "retriever", "name": "query.retrieve"}]


def test_failures_do_not_export_exception_text():
    exits = []
    class FakeManager:
        def __enter__(self):
            return SimpleNamespace(update=lambda **kwargs: exits.append(kwargs))
        def __exit__(self, *args):
            exits.append(args)
    fake = SimpleNamespace(start_as_current_observation=lambda **kwargs: FakeManager())
    with patch.dict(os.environ, {"LANGFUSE_PUBLIC_KEY": "public-test", "LANGFUSE_SECRET_KEY": "secret-test"}), \
         patch.dict(sys.modules, {"langfuse": SimpleNamespace(get_client=lambda: fake)}):
        langfuse_tracing._client.cache_clear()
        try:
            with langfuse_tracing.trace_step("query.workflow"):
                raise ValueError("private document text")
        except ValueError:
            pass
    langfuse_tracing._client.cache_clear()
    assert exits == [{"level": "ERROR", "status_message": "Operation failed"}, (None, None, None)]
