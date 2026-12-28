"""Define safe, stable error response data for internal API failures."""

from pydantic import BaseModel


class ApiError(BaseModel):
    """Represent an error without exposing provider or document details."""

    code: str
    message: str
