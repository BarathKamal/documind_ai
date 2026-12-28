"""Translate safe domain failures into stable HTTP responses for FastAPI."""

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from exceptions.document_exceptions import DocumentError
from exceptions.llm_exceptions import AnswerGenerationError, QueryDeadlineExceeded


def register_exception_handlers(app: FastAPI) -> None:
    """Register safe mappings for validation, dependency and model failures."""

    @app.exception_handler(DocumentError)
    async def handle_document_error(request: Request, error: DocumentError) -> JSONResponse:
        """Return a domain error's approved status, code and public message."""
        return JSONResponse(status_code=error.status, content={"code": error.code, "message": error.message})

    @app.exception_handler(RequestValidationError)
    async def handle_invalid_request(request: Request, error: RequestValidationError) -> JSONResponse:
        return JSONResponse(status_code=422, content={"code": "INVALID_REQUEST",
                                                       "message": "The request did not pass validation."})

    @app.exception_handler(QueryDeadlineExceeded)
    async def handle_timeout(request: Request, error: QueryDeadlineExceeded) -> JSONResponse:
        return JSONResponse(status_code=504, content={"code": "RAG_TIMEOUT",
                                                      "message": "The query service timed out."})

    @app.exception_handler(AnswerGenerationError)
    async def handle_answer_error(request: Request, error: AnswerGenerationError) -> JSONResponse:
        """Hide model-provider details behind the stable unavailable response."""
        return JSONResponse(
            status_code=503,
            content={"code": "RAG_UNAVAILABLE", "message": "The answer service is temporarily unavailable."},
        )
