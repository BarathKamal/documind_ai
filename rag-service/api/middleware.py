"""Authenticate internal FastAPI requests with the configured service token."""

import hmac

from fastapi import Header, HTTPException, status

from app.config import settings


def require_service_token(x_service_token: str | None = Header(default=None, alias="X-Service-Token")) -> None:
    """Reject internal API calls without a constant-time matching service token."""
    expected = settings.rag_service_token.get_secret_value()
    if x_service_token is None or not hmac.compare_digest(x_service_token.encode('utf-8'), expected.encode('utf-8')):
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Invalid service credentials.")
