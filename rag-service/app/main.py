"""FastAPI application entry point for the DocuMind RAG service."""

from fastapi import FastAPI

from app.config import settings

app = FastAPI(
    title="DocuMind RAG Service",
    version="0.1.0",
    description="Internal document retrieval and answer generation service.",
)

# Keep settings loaded and validated at startup. API routes are introduced in
# their feature tasks so this foundation can be wired into Compose first.
app.state.settings = settings
