"""Expose an authenticated dependency readiness endpoint for Spring Boot."""

from fastapi import APIRouter, Depends

from api.middleware import require_service_token
from app.dependencies import get_storage_components
from exceptions.document_exceptions import DependencyUnavailable
from schemas.api.health import HealthResponse

router = APIRouter()


@router.get("/health", response_model=HealthResponse, dependencies=[Depends(require_service_token)])
def check_health() -> HealthResponse:
    """Verify Chroma connectivity and the locally loaded embedding model."""
    try:
        embeddings, vector_store = get_storage_components()
        vector_store.check_health()
        if embeddings.dimension < 1:
            raise DependencyUnavailable()
    except DependencyUnavailable:
        raise
    except Exception as error:
        raise DependencyUnavailable() from error
    return HealthResponse(status="UP", vectorStore="UP", embeddingModel="READY")
