"""Generate evidence-grounded, structured answers from validated retrieved chunks."""

import json
from collections.abc import Mapping, Sequence
from pathlib import Path
from typing import Any

from pydantic import ValidationError

from exceptions.llm_exceptions import AnswerGenerationError
from schemas.internal.answer import AnswerResult
from schemas.internal.citation import Citation
from schemas.internal.retrieval import RetrievedChunk

NO_CONTEXT_ANSWER = "I could not find this in your documents."
INVALID_OUTPUT_ANSWER = "I could not verify a safe answer from your documents."


class AnswerAgent:
    """Use a structured-output chat model to answer only from retrieved evidence."""

    def __init__(self, model: Any, prompt_path: Path | None = None) -> None:
        """Create the agent with an injectable model and optional prompt location."""
        self._model = model
        self._prompt_path = prompt_path or Path(__file__).resolve().parents[1] / "prompts" / "answer_prompt.txt"

    def answer(
        self,
        question: str,
        evidence: Sequence[RetrievedChunk],
        chat_history: Sequence[Mapping[str, str]] = (),
    ) -> AnswerResult:
        """Generate and validate a cited answer, returning a safe no-context result when evidence is empty."""
        if not evidence:
            return AnswerResult(answer=NO_CONTEXT_ANSWER, grounded=False, blocked=False,
                                reason="no_relevant_context")
        prompt = self._build_prompt(question, evidence, chat_history)
        try:
            structured_model = self._model.with_structured_output(AnswerResult)
            raw_result = structured_model.invoke(prompt)
            result = raw_result if isinstance(raw_result, AnswerResult) else AnswerResult.model_validate(raw_result)
        except (ValidationError, ValueError, TypeError) as error:
            raise AnswerGenerationError("Answer Agent returned an invalid structured result.") from error
        except Exception as error:
            raise AnswerGenerationError("Answer Agent model request failed.") from error
        return self._validate_result(result, evidence)

    def _build_prompt(
        self,
        question: str,
        evidence: Sequence[RetrievedChunk],
        chat_history: Sequence[Mapping[str, str]],
    ) -> str:
        """Render the fixed prompt with JSON-encoded question, context, and evidence data."""
        template = self._prompt_path.read_text(encoding="utf-8")
        values = {
            "question": question,
            "chat_history": json.dumps(list(chat_history), ensure_ascii=False),
            "evidence": json.dumps([item.model_dump(mode="json") for item in evidence], ensure_ascii=False),
        }
        for key, value in values.items():
            template = template.replace("{" + key + "}", value)
        return template

    def _validate_result(self, result: AnswerResult, evidence: Sequence[RetrievedChunk]) -> AnswerResult:
        """Reject citations outside supplied evidence and inconsistent grounded outcomes."""
        if result.blocked:
            if result.sources or result.grounded:
                return self._invalid_output()
            return result
        if not result.grounded:
            if result.sources:
                return self._invalid_output()
            return result
        allowed = {item.chunk_id: Citation.from_evidence(item) for item in evidence}
        if not result.sources or any(source.chunk_id not in allowed for source in result.sources):
            return self._invalid_output()
        for source in result.sources:
            if source != allowed[source.chunk_id]:
                return self._invalid_output()
        return result

    def _invalid_output(self) -> AnswerResult:
        """Build the safe fallback used when the model output fails citation checks."""
        return AnswerResult(answer=INVALID_OUTPUT_ANSWER, grounded=False, blocked=False,
                            reason="output_validation_failed")
