"""Abstract AI provider interfaces (LLM, STT, TTS) and normalized results."""

from __future__ import annotations

from abc import ABC, abstractmethod
from dataclasses import dataclass, field
from typing import Any


@dataclass(frozen=True)
class LLMResult:
    assistant_draft_text: str
    proposed_tools: list[dict[str, Any]]
    suggested_emotion: str
    provider: str
    simulated: bool
    latency_ms: int
    usage: dict[str, Any] = field(default_factory=dict)


@dataclass(frozen=True)
class STTResult:
    text: str
    confidence: float
    provider: str
    simulated: bool
    latency_ms: int


@dataclass(frozen=True)
class TTSResult:
    audio_bytes: bytes
    sample_rate_hz: int
    audio_format: str
    channels: int
    content_type: str
    duration_ms: int
    provider: str
    simulated: bool
    latency_ms: int


class LLMProvider(ABC):
    @abstractmethod
    async def generate_turn(
        self,
        *,
        system_prompt: str,
        user_text: str,
        history: list[dict[str, str]],
        allowed_devices: list[dict[str, Any]],
        allowed_robots: list[dict[str, Any]],
        allowed_tools: list[dict[str, Any]],
    ) -> LLMResult:
        """Analyze user text + safe context and return draft response + proposed tool calls."""


class STTProvider(ABC):
    @abstractmethod
    async def transcribe(
        self,
        *,
        pcm_s16le_16khz: bytes,
        language_hint: str,
        mock_hint: str | None = None,
    ) -> STTResult:
        """Transcribe validated 16kHz mono PCM audio into text."""


class TTSProvider(ABC):
    @abstractmethod
    async def synthesize(
        self,
        *,
        text: str,
        language: str,
        target_sample_rate_hz: int = 16000,
        emotion: str | None = None,
    ) -> TTSResult:
        """Synthesize text into playable WAV/PCM audio."""
