"""Deterministic routing rules for retrieval outcomes in the two-agent workflow."""

from typing import Literal

from schemas.internal.retrieval import RetrievalResult

WorkflowRoute = Literal["answer", "fallback"]


def route_retrieval(result: RetrievalResult) -> WorkflowRoute:
    """Send relevant evidence to the Answer Agent and all other outcomes to fallback handling."""
    return "answer" if result.status == "relevant" else "fallback"
