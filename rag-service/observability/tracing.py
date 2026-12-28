"""Request timing and correlation IDs without logging document or prompt content."""
import logging
from time import monotonic
from uuid import uuid4

from fastapi import FastAPI, Request

_logger = logging.getLogger("uvicorn.error.documind.requests")


def register_request_tracing(app: FastAPI):
    @app.middleware("http")
    async def trace_request(request: Request, call_next):
        request_id = uuid4().hex
        started = monotonic()
        status = 500
        try:
            response = await call_next(request)
            status = response.status_code
            response.headers["X-Request-ID"] = request_id
            return response
        finally:
            route = request.scope.get("route")
            _logger.info("request=%s method=%s route=%s status=%s duration_ms=%.1f", request_id,
                         request.method, getattr(route, "path", "unmatched"), status,
                         (monotonic() - started) * 1000)
