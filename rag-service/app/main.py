"""FastAPI application entry point for the DocuMind RAG service."""

from fastapi import FastAPI

from app.config import settings
from exceptions.handlers import register_exception_handlers
from routers.health import router as health_router
from routers.query import router as query_router

app = FastAPI(
    title="DocuMind RAG Service",
    version="0.1.0",
    description="Internal document retrieval and answer generation service.",
)

# Keep settings loaded and validated at startup and mount the internal API routes.
app.state.settings = settings
app.include_router(query_router)
app.include_router(health_router)
register_exception_handlers(app)
