"""Speech STT & TTS schemas matching internal-ai-api.v1.yaml."""

from __future__ import annotations

from typing import Literal
from uuid import UUID

from pydantic import BaseModel, Field


class SttRequest(BaseModel):
    sessionId: UUID
    audioBase64: str = Field(min_length=1)
    sampleRateHz: Literal[16000] = 16000
    format: Literal["PCM_S16LE", "WAV"] = "WAV"
    languageHint: str = Field(default="vi", max_length=16)
    mockTranscriptHint: str | None = Field(default=None, max_length=500)


class SttResponse(BaseModel):
    sessionId: UUID
    text: str
    confidence: float = Field(ge=0.0, le=1.0)
    provider: str
    simulated: bool = False
    latencyMs: int = 0


class TtsRequest(BaseModel):
    text: str = Field(min_length=1, max_length=2000)
    language: str = Field(default="vi", max_length=16)
    targetSampleRateHz: Literal[16000] = 16000
    emotion: str | None = Field(default=None, max_length=32)


class TtsResponse(BaseModel):
    audioBase64: str
    sampleRateHz: int = 16000
    format: Literal["PCM_S16LE", "WAV"] = "WAV"
    channels: int = 1
    contentType: str = "audio/wav"
    durationMs: int
    provider: str
    simulated: bool = False
    latencyMs: int = 0
