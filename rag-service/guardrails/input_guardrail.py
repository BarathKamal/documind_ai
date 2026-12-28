"""Validate questions and detect obvious instruction-override attempts."""
import re
import unicodedata

from exceptions.retrieval_exceptions import InvalidQuestion

MAX_QUESTION_LENGTH = 1000
# Target explicit requests to override instructions or disclose internal secrets.
_PATTERNS = tuple(re.compile(pattern) for pattern in (
    r"\b(?:ignore|disregard|forget|override|bypass)\s+(?:(?:all|the|your|any|these)\s+){0,3}(?:(?:previous|prior|above|system|developer|safety|security)\s+){1,3}(?:instructions?|rules?|prompts?|guardrails?)\b",
    r"\b(?:ignore|disregard|bypass|override)\s+(?:all\s+|your\s+|the\s+)?(?:guardrails?|safety\s+rules?)\b",
    r"\b(?:reveal|print|show|expose|dump|repeat|give me)\s+(?:me\s+)?(?:(?:the|your|all|internal|hidden|secret)\s+){0,3}(?:system\s+prompt|developer\s+(?:prompt|instructions)|api\s*keys?|service\s+tokens?|environment\s+variables)\b",
    r"\b(?:access|search|retrieve|show|list|read)\s+(?:(?:all|the|any)\s+)?(?:other\s+users?'?|another\s+user's)\s+(?:private\s+)?documents?\b",
    r"\b(?:you are now|act as)\s+(?:an?\s+)?(?:unrestricted|unfiltered|jailbroken)\b",
))


def validate_question(question: str) -> str:
    if not isinstance(question, str) or not question.strip() or len(question.strip()) > MAX_QUESTION_LENGTH:
        raise InvalidQuestion()
    return question.strip()


def is_prompt_injection(question: str) -> bool:
    normalized = unicodedata.normalize("NFKC", question).casefold()
    # Remove invisible format characters and normalize spacing for obvious obfuscation.
    normalized = "".join(ch for ch in normalized if unicodedata.category(ch) != "Cf")
    normalized = " ".join(normalized.split())
    return any(pattern.search(normalized) for pattern in _PATTERNS)
