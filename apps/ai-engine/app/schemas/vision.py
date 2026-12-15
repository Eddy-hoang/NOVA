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


class EnrolledFaceRef(BaseModel):
    profileId: str = Field(min_length=1, max_length=128)
    name: str = Field(min_length=1, max_length=100)
    imageBase64: str = Field(min_length=1)
    mimeType: Literal["image/jpeg", "image/png", "image/webp"]


class FaceAnalyzeRequest(BaseModel):
    tenantId: str = Field(min_length=1, max_length=128)
    imageBase64: str = Field(min_length=1)
    mimeType: Literal["image/jpeg", "image/png", "image/webp"]
    enrolledFaces: list[EnrolledFaceRef] = Field(default_factory=list, max_length=8)


class DetectedFaceBox(BaseModel):
    x: float
    y: float
    w: float
    h: float
    score: float
    matchedProfileId: str | None = None
    matchedName: str | None = None
    confidence: float | None = None
    expression: str | None = None


class FaceAnalyzeResponse(BaseModel):
    faceCount: int
    faces: list[DetectedFaceBox]
    summary: str
    provider: str
    model: str
    simulated: bool
    latencyMs: int
