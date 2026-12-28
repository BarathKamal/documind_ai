"""Use the shared chat model to contextualize questions and propose one retry."""
from pathlib import Path

from guardrails.system_guardrail import guarded_messages
from pydantic import ValidationError

from exceptions.llm_exceptions import AnswerGenerationError
from models.token_limit import fits_context
from schemas.internal.rewrite import RewrittenQuery


class QueryRewriter:
    def __init__(self, model, model_name: str, input_token_limit: int):
        self._model = model
        self._model_name = model_name
        self._input_token_limit = input_token_limit
        self._prompt = (Path(__file__).resolve().parents[1] / "prompts" / "retriever_prompt.txt").read_text(encoding="utf-8")

    def rewrite(self, question: str, history, *, previous_query: str | None = None,
                documents=()) -> str | None:
        payload = {"question": question, "history": [item.model_dump() for item in history],
                   "previous_query": previous_query,
                   "authorized_documents": [item.model_dump() for item in documents[:50]]}
        messages = guarded_messages(self._prompt, payload)
        # The question remains intact; trim optional oldest history and filenames if needed.
        while not fits_context(messages, self._model_name, self._input_token_limit):
            if payload["history"]:
                payload["history"].pop(0)
            elif payload["authorized_documents"]:
                payload["authorized_documents"].pop()
            else:
                return None
            messages = guarded_messages(self._prompt, payload)
        try:
            value = self._model.with_structured_output(RewrittenQuery).invoke(messages)
            result = value if isinstance(value, RewrittenQuery) else RewrittenQuery.model_validate(value)
        except (ValidationError, ValueError, TypeError) as error:
            raise AnswerGenerationError("The query rewrite was invalid.") from error
        except AnswerGenerationError:
            raise
        except Exception as error:
            raise AnswerGenerationError("The query rewrite service was unavailable.") from error
        return result.query.strip() if result.query and result.query.strip() else None
