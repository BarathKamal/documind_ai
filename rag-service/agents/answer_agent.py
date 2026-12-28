"""Generate evidence-grounded, structured answers from validated retrieved chunks."""

import json
from collections.abc import Mapping, Sequence
from pathlib import Path
from typing import Any

from pydantic import ValidationError

from exceptions.llm_exceptions import AnswerGenerationError
from guardrails.output_guardrail import INVALID_OUTPUT_ANSWER, NO_CONTEXT_ANSWER, invalid_output, validate_answer_output
from schemas.internal.answer import AnswerResult
from schemas.internal.retrieval import RetrievedChunk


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
        """Apply output-state, disclosure and evidence citation guardrails."""
        return validate_answer_output(result, evidence)

    def _invalid_output(self) -> AnswerResult:
        """Build the safe fallback used when the model output fails citation checks."""
        return invalid_output()
