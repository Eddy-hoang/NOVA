"""Phase 8 RAG schemas (/internal/v1/rag/*) matching Java AiEngineClient field-for-field."""

from __future__ import annotations

from typing import Any, Literal

from pydantic import BaseModel, Field


class RagIndexRequest(BaseModel):
    tenantId: str = Field(min_length=1, max_length=128)
    documentId: str = Field(min_length=1, max_length=128)
    title: str = Field(min_length=1, max_length=500)
    content: str = Field(min_length=1, max_length=1_000_000)
    metadata: dict[str, Any] = Field(default_factory=dict)


class RagIndexResponse(BaseModel):
    documentId: str
    tenantId: str
    chunkCount: int
    embeddingModel: str
    embeddingDim: int
    storage: Literal["pgvector", "memory"]


class RagDeleteResponse(BaseModel):
    documentId: str
    deletedChunks: int


class RagQueryRequest(BaseModel):
    tenantId: str = Field(min_length=1, max_length=128)
    query: str = Field(min_length=1, max_length=4000)
    topK: int = Field(default=5, ge=1, le=10)
    documentIds: list[str] | None = None


class Citation(BaseModel):
    chunkId: str
    documentId: str
    title: str
    chunkIndex: int
    excerpt: str
    score: float


class RagQueryResponse(BaseModel):
    answer: str
    grounded: bool
    citations: list[Citation]
    provider: str
    model: str
    simulated: bool
