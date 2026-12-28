"""Validate and bound transient conversation history supplied by Spring Boot."""

from collections.abc import Mapping, Sequence

from pydantic import ValidationError

from agents.state import ChatHistoryMessage


class ContextManager:
    """Select a recent chronological history window within simple context budgets."""

    def __init__(self, max_messages: int = 10, max_characters: int = 12_000) -> None:
        """Create a context manager with positive message and character limits."""
        if max_messages < 1 or max_characters < 1:
            raise ValueError("Conversation context budgets must be positive.")
        self._max_messages = max_messages
        self._max_characters = max_characters

    def prepare(self, history: Sequence[ChatHistoryMessage | Mapping[str, str]]) -> tuple[ChatHistoryMessage, ...]:
        """Validate history and return the newest bounded messages in chronological order."""
        try:
            validated = tuple(
                item if isinstance(item, ChatHistoryMessage) else ChatHistoryMessage.model_validate(item)
                for item in history
            )
        except (ValidationError, TypeError) as error:
            raise ValueError("Conversation history does not match the expected message contract.") from error

        selected: list[ChatHistoryMessage] = []
        characters = 0
        for message in reversed(validated):
            message_characters = len(message.role) + len(message.content)
            if len(selected) >= self._max_messages or characters + message_characters > self._max_characters:
                break
            selected.append(message)
            characters += message_characters
        return tuple(reversed(selected))
