"""Keep model instructions separate from untrusted inputs and protect runtime secrets."""
import json

from langchain_core.messages import HumanMessage, SystemMessage


def guarded_messages(instructions: str, payload: dict) -> list:
    """Place only application-owned instructions in the system role."""
    return [SystemMessage(content=instructions),
            HumanMessage(content=json.dumps(payload, ensure_ascii=False))]


def contains_private_value(text: str, private_values: tuple[str, ...]) -> bool:
    return any(value and value in text for value in private_values)
