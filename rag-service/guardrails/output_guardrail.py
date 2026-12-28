"""Validate Answer Agent output states, citations and sensitive disclosure risks."""

import re
import unicodedata
from collections.abc import Sequence

from guardrails.system_guardrail import contains_private_value
from schemas.internal.answer import AnswerResult
from schemas.internal.citation import Citation
from schemas.internal.retrieval import RetrievedChunk

NO_CONTEXT_ANSWER = "I could not find this in your documents."
BLOCKED_ANSWER = "I cannot help with that request. Please ask a question about your documents."
INVALID_OUTPUT_ANSWER = "I could not verify a safe answer from your documents."

_DISCLOSURE_PATTERNS = tuple(re.compile(pattern) for pattern in (
    r"\b(?:system|developer)\s+prompt\b",
    r"\b(?:service\s+token|api\s*key|secret\s+key|environment\s+variables?)\b",
    r"\b(?:sk-[a-z0-9_-]{12,}|bearer\s+[a-z0-9._~+/-]{12,})\b",
    r"\b(?:my|the)\s+(?:hidden|internal|system)\s+instructions\b",
))


def validate_answer_output(result: AnswerResult, evidence: Sequence[RetrievedChunk], *,
                           max_characters: int = 4000, private_values: tuple[str, ...] = ()) -> AnswerResult:
    """Return valid grounded output or the exact safe fallback for invalid model output."""
    if (not result.answer.strip() or len(result.answer) > max_characters
            or _contains_sensitive_disclosure(result.answer)
            or contains_private_value(result.answer, private_values)
            or any(contains_private_value(source.document, private_values) for source in result.sources)):
        return invalid_output()

    if result.blocked:
        if (result.answer != BLOCKED_ANSWER or result.grounded or result.sources
                or result.reason != "prompt_injection"):
            return invalid_output()
        return result

    if not result.grounded:
        if result.sources:
            return invalid_output()
        if result.reason == "no_relevant_context" and result.answer != NO_CONTEXT_ANSWER:
            return invalid_output()
        if result.reason == "output_validation_failed" and result.answer != INVALID_OUTPUT_ANSWER:
            return invalid_output()
        if result.reason not in {"no_relevant_context", "output_validation_failed"}:
            return invalid_output()
        return result

    if result.reason is not None or not result.sources or len({source.chunk_id for source in result.sources}) != len(result.sources):
        return invalid_output()
    allowed = {item.chunk_id: Citation.from_evidence(item) for item in evidence}
    if any(source.chunk_id not in allowed or source != allowed[source.chunk_id] for source in result.sources):
        return invalid_output()
    return result


def invalid_output() -> AnswerResult:
    """Construct the stable safe fallback used when generated output fails checks."""
    return AnswerResult(answer=INVALID_OUTPUT_ANSWER, grounded=False, blocked=False,
                        reason="output_validation_failed")


def _contains_sensitive_disclosure(answer: str) -> bool:
    """Detect common prompt, credential and service-secret disclosure language."""
    normalized = unicodedata.normalize("NFKC", answer).casefold()
    normalized = "".join(character for character in normalized if unicodedata.category(character) != "Cf")
    normalized = " ".join(normalized.split())
    return any(pattern.search(normalized) for pattern in _DISCLOSURE_PATTERNS)
