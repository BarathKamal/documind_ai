"""Create the OpenAI model adapter with a deadline shared by all query stages."""
from time import sleep

from langchain_openai import ChatOpenAI
from openai import APIConnectionError, APIStatusError, APITimeoutError

from exceptions.llm_exceptions import QueryDeadlineExceeded

from app.config import Settings, settings
from models.token_limit import remaining_seconds


class _StructuredCall:
    def __init__(self, config: Settings, schema):
        self._config = config
        self._schema = schema

    def invoke(self, messages):
        config = self._config
        for attempt in range(config.openai_max_retries + 1):
            # Recalculate against the overall request deadline before every provider attempt.
            timeout = remaining_seconds(config.openai_timeout_seconds)
            client = ChatOpenAI(model=config.openai_model, api_key=config.openai_api_key.get_secret_value(),
                                timeout=timeout, max_retries=0, max_tokens=config.openai_max_output_tokens)
            try:
                return client.with_structured_output(self._schema).invoke(messages)
            except (APIConnectionError, APIStatusError) as error:
                transient = isinstance(error, APIConnectionError) or error.status_code in (408, 409, 429) or error.status_code >= 500
                if not transient or attempt >= config.openai_max_retries or remaining_seconds(timeout) <= 0.25:
                    if isinstance(error, APITimeoutError):
                        raise QueryDeadlineExceeded("The model request timed out.") from error
                    raise
                sleep(0.25)


class ChatModel:
    def __init__(self, config: Settings):
        self._config = config

    def with_structured_output(self, schema):
        return _StructuredCall(self._config, schema)


def create_chat_model(config: Settings = settings) -> ChatModel:
    if config.openai_api_key is None or not config.openai_api_key.get_secret_value().strip():
        raise ValueError("DOCUMIND_OPENAI_API_KEY must be configured before creating the chat model.")
    return ChatModel(config)
