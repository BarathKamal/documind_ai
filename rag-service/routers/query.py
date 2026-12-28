"""Expose the authenticated, scoped question answering endpoint."""

from fastapi import APIRouter, Depends

from agents.state import ChatHistoryMessage
from api.middleware import require_service_token
from app.dependencies import get_query_service
from schemas.api.query import QueryRequest, QueryResponse, QuerySource
from schemas.internal.retrieval import RetrievalScope
from services.query_service import QueryService

router = APIRouter()


@router.post("/query", response_model=QueryResponse, dependencies=[Depends(require_service_token)])
def query_documents(request: QueryRequest, service: QueryService = Depends(get_query_service)) -> QueryResponse:
    """Run one authorized question and serialize only validated answer citations."""
    scope = RetrievalScope(
        user_id=request.userId,
        allowed_document_ids=request.allowedDocumentIds,
        document_id=request.documentId,
    )
    result = service.query(
        request.question,
        scope,
        tuple(ChatHistoryMessage(role=item.role, content=item.content) for item in request.chatHistory),
    )
    return QueryResponse(
        answer=result.answer,
        sources=tuple(
            QuerySource(
                documentId=source.document_id,
                document=source.document,
                page=source.page,
                chunkId=source.chunk_id,
                score=source.score,
            )
            for source in result.sources
        ),
        grounded=result.grounded,
        blocked=result.blocked,
        reason=result.reason,
    )
