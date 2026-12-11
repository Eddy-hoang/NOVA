"""Phase 8 Vision/OCR schemas (/internal/v1/vision/analyze)."""

from __future__ import annotations

from typing import Literal

from pydantic import BaseModel, Field


class VisionAnalyzeRequest(BaseModel):
    tenantId: str = Field(min_length=1, max_length=128)
    mode: Literal["OCR", "STUDY_ASSIST", "DESCRIBE"]
    prompt: str | None = Field(default=None, max_length=2000)
    imageBase64: str = Field(min_length=1)
    mimeType: Literal["image/jpeg", "image/png", "image/webp"]


class VisionAnalyzeResponse(BaseModel):
    mode: str
    extractedText: str
    summary: str
    provider: str
    model: str
    simulated: bool
    latencyMs: int
