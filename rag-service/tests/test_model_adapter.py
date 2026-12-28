"""Exercise the real LangChain/OpenAI adapter against a synthetic HTTP transport."""
import json

import httpx
import pytest

from app.config import Settings
from models import llm
from models.token_limit import query_deadline, remaining_seconds
from schemas.internal.rewrite import RewrittenQuery
from exceptions.llm_exceptions import AnswerGenerationError
from guardrails.system_guardrail import guarded_messages


def test_openai_adapter_structured_output_and_transient_retry(monkeypatch):
    actual_factory = llm.ChatOpenAI
    calls = []

    def respond(request):
        payload = json.loads(request.content)
        calls.append(payload)
        assert payload["messages"][0]["role"] == "system"
        assert payload["messages"][1]["role"] == "user"
        if len(calls) == 1:
            return httpx.Response(429, json={"error": {"message": "synthetic rate limit", "type": "rate_limit_error"}})
        return httpx.Response(200, json={
            "id": "chatcmpl-ci", "object": "chat.completion", "created": 1, "model": "gpt-4.1-mini",
            "choices": [{"index": 0, "message": {"role": "assistant", "content": '{"query":"annual leave"}'},
                         "finish_reason": "stop"}],
            "usage": {"prompt_tokens": 12, "completion_tokens": 4, "total_tokens": 16},
        })

    with httpx.Client(transport=httpx.MockTransport(respond)) as client:
        monkeypatch.setattr(llm, "ChatOpenAI", lambda **values: actual_factory(**values, http_client=client))
        config = Settings(rag_service_token="synthetic-token", openai_api_key="test-only-api-key",
                          openai_timeout_seconds=3, openai_max_retries=1)
        with query_deadline(5):
            result = llm.create_chat_model(config).with_structured_output(RewrittenQuery).invoke(
                guarded_messages("Return a standalone query.", {"question": "leave?"}))
        assert result.query == "annual leave"
    assert len(calls) == 2


def test_expired_deadline_rejects_model_work():
    with query_deadline(0):
        with pytest.raises(AnswerGenerationError):
            remaining_seconds(1)
