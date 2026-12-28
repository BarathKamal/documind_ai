"""Authenticated multipart upload endpoint for durable document indexing."""
from typing import Annotated

from fastapi import APIRouter, Depends, File, Form, UploadFile
from starlette.concurrency import run_in_threadpool

from api.middleware import require_service_token
from app.dependencies import get_ingestion_service
from schemas.api.ingestion import IngestionMetadata, IngestionResponse
from services.ingestion_service import IngestionService
from utils.validators import MAX_DOCUMENT_BYTES, validate_file

router = APIRouter(tags=["ingestion"])


@router.post("/ingest", response_model=IngestionResponse, dependencies=[Depends(require_service_token)])
async def ingest(file: Annotated[UploadFile, File()],
                 userId: Annotated[int, Form(gt=0, le=9_223_372_036_854_775_807)],
                 documentId: Annotated[int, Form(gt=0, le=9_223_372_036_854_775_807)],
                 filename: Annotated[str, Form(min_length=1, max_length=255)],
                 service: Annotated[IngestionService, Depends(get_ingestion_service)]) -> IngestionResponse:
    try:
        data = await file.read(MAX_DOCUMENT_BYTES + 1)
        validate_file(filename, file.content_type, data)
        metadata = IngestionMetadata(userId=userId, documentId=documentId, filename=filename)
        return await run_in_threadpool(service.ingest, metadata, file.content_type, data)
    finally:
        await file.close()
