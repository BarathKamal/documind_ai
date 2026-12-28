"""Authenticated, idempotent owner-scoped vector deletion."""
from typing import Annotated

from fastapi import APIRouter, Depends, Path, Query, Response

from api.middleware import require_service_token
from app.dependencies import get_document_service
from schemas.api.documents import DocumentScope
from services.document_service import DocumentService

router = APIRouter(tags=["documents"])


@router.delete("/documents/{id}", status_code=204, response_class=Response,
               dependencies=[Depends(require_service_token)])
def delete_document(id: Annotated[int, Path(gt=0, le=9_223_372_036_854_775_807)],
                    userId: Annotated[int, Query(gt=0, le=9_223_372_036_854_775_807)],
                    service: Annotated[DocumentService, Depends(get_document_service)]) -> Response:
    service.delete(DocumentScope(userId=userId, documentId=id))
    return Response(status_code=204)
