"""Generate a bounded answer, verify citation provenance and self-check grounding."""
from collections.abc import Mapping, Sequence
from pathlib import Path
from typing import Any

from pydantic import ValidationError

from exceptions.llm_exceptions import AnswerGenerationError
from guardrails.output_guardrail import INVALID_OUTPUT_ANSWER, NO_CONTEXT_ANSWER, invalid_output, validate_answer_output
from guardrails.system_guardrail import guarded_messages
from models.token_limit import fits_context
from observability.langfuse_tracing import trace_step
from schemas.internal.answer import AnswerResult
from schemas.internal.grounding import GroundingVerdict
from schemas.internal.retrieval import RetrievedChunk


class AnswerAgent:
    def __init__(self, model: Any, prompt_path: Path | None = None, *,
                 model_name: str = "gpt-4.1-mini", input_token_limit: int = 12000,
                 max_answer_characters: int = 4000, private_values: tuple[str, ...] = ()):
        self._model = model
        self._prompt_path = prompt_path or Path(__file__).resolve().parents[1] / "prompts" / "answer_prompt.txt"
        self._grounding_prompt = Path(__file__).resolve().parents[1] / "prompts" / "grounding_prompt.txt"
        self._model_name = model_name
        self._input_token_limit = input_token_limit
        self._max_answer_characters = max_answer_characters
        self._private_values = private_values

    def answer(self, question: str, evidence: Sequence[RetrievedChunk],
               chat_history: Sequence[Mapping[str, str]] = ()) -> AnswerResult:
        if not evidence:
            return self._no_context()
        # Preserve ranked evidence and latest history within the model's input budget.
        selected = list(evidence)
        history = list(chat_history)
        prompt = self._prompt_path.read_text(encoding="utf-8")
        messages = self._build_prompt(prompt, question, selected, history)
        while not fits_context(messages, self._model_name, self._input_token_limit):
            if history:
                history.pop(0)
            elif selected:
                selected.pop()
            else:
                return self._no_context()
            if not selected:
                return self._no_context()
            messages = self._build_prompt(prompt, question, selected, history)
        try:
            with trace_step("model.generate_answer"):
                raw_result = self._model.with_structured_output(AnswerResult).invoke(messages)
            result = raw_result if isinstance(raw_result, AnswerResult) else AnswerResult.model_validate(raw_result)
        except (ValidationError, ValueError, TypeError):
            return invalid_output()
        except AnswerGenerationError:
            raise
        except Exception as error:
            raise AnswerGenerationError("Answer Agent model request failed.") from error

        validated = validate_answer_output(result, selected, max_characters=self._max_answer_characters,
                                           private_values=self._private_values)
        if not validated.grounded:
            return validated
        return validated if self._verify_grounding(question, validated, selected) else invalid_output()

    def _build_prompt(self, instructions, question, evidence, history):
        return guarded_messages(instructions, {"question": question, "chat_history": history,
                                               "evidence": [item.model_dump(mode="json") for item in evidence],
                                               "max_answer_characters": self._max_answer_characters})

    def _verify_grounding(self, question, result, evidence) -> bool:
        cited = {source.chunk_id for source in result.sources}
        selected = [item.model_dump(mode="json") for item in evidence if item.chunk_id in cited]
        instructions = self._grounding_prompt.read_text(encoding="utf-8")
        messages = guarded_messages(instructions, {"question": question, "answer": result.answer,
                                                   "cited_evidence": selected})
        if not fits_context(messages, self._model_name, self._input_token_limit):
            return False
        try:
            with trace_step("model.verify_grounding"):
                raw = self._model.with_structured_output(GroundingVerdict).invoke(messages)
            verdict = raw if isinstance(raw, GroundingVerdict) else GroundingVerdict.model_validate(raw)
            return verdict.supported
        except (ValidationError, ValueError, TypeError):
            return False
        except AnswerGenerationError:
            raise
        except Exception as error:
            raise AnswerGenerationError("Answer grounding verification failed.") from error

    @staticmethod
    def _no_context():
        return AnswerResult(answer=NO_CONTEXT_ANSWER, grounded=False, blocked=False, reason="no_relevant_context")
