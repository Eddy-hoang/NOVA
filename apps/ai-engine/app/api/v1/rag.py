"""Internal RAG endpoints (/internal/v1/rag/*) with strict tenant isolation."""

from __future__ import annotations

from functools import lru_cache

from fastapi import APIRouter, Depends, Query

from app.core.config import Settings, get_settings
from app.core.security import verify_internal_service_auth
from app.rag.service import RagService
from app.rag.store import VectorStore, build_vector_store
from app.schemas.rag import (
    RagDeleteResponse,
    RagIndexRequest,
    RagIndexResponse,
    RagQueryRequest,
    RagQueryResponse,
)

router = APIRouter(prefix="/rag", tags=["RAG"], dependencies=[Depends(verify_internal_service_auth)])


@lru_cache
def get_vector_store() -> VectorStore:
    settings = get_settings()
    return build_vector_store(
        database_url=settings.ai_database_url,
        allow_memory_fallback=settings.ai_rag_allow_memory_fallback,
    )


def get_rag_service(
    settings: Settings = Depends(get_settings),
    store: VectorStore = Depends(get_vector_store),
) -> RagService:
    return RagService(settings=settings, store=store)


@router.post("/index", response_model=RagIndexResponse)
async def index_document(
    req: RagIndexRequest,
    service: RagService = Depends(get_rag_service),
) -> RagIndexResponse:
    return await service.index_document(req)


@router.delete("/documents/{documentId}", response_model=RagDeleteResponse)
async def delete_document(
    documentId: str,
    tenantId: str = Query(..., min_length=1, max_length=128),
    service: RagService = Depends(get_rag_service),
) -> RagDeleteResponse:
    return service.delete_document(tenant_id=tenantId, document_id=documentId)


@router.post("/query", response_model=RagQueryResponse)
async def query_documents(
    req: RagQueryRequest,
    service: RagService = Depends(get_rag_service),
) -> RagQueryResponse:
    return await service.query(req)
