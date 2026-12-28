"""Environment-configured OpenAI chat model factory for the Answer Agent."""

from langchain_openai import ChatOpenAI

from app.config import Settings, settings


def create_chat_model(config: Settings = settings) -> ChatOpenAI:
    """Create a bounded OpenAI chat client without exposing the configured secret."""
    if config.openai_api_key is None:
        raise ValueError("DOCUMIND_OPENAI_API_KEY must be configured before creating the chat model.")
    if config.openai_timeout_seconds <= 0:
        raise ValueError("DOCUMIND_OPENAI_TIMEOUT_SECONDS must be positive.")
    if config.openai_max_retries < 0:
        raise ValueError("DOCUMIND_OPENAI_MAX_RETRIES cannot be negative.")
    return ChatOpenAI(
        model=config.openai_model,
        api_key=config.openai_api_key.get_secret_value(),
        timeout=config.openai_timeout_seconds,
        max_retries=config.openai_max_retries,
    )
