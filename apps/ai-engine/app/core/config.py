"""Configuration management for NOVA AI Engine."""

from __future__ import annotations

from functools import lru_cache
from pathlib import Path
from typing import Literal

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict

_REPO_ROOT = Path(__file__).resolve().parents[4]
_ROOT_ENV = _REPO_ROOT / ".env"


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=str(_ROOT_ENV) if _ROOT_ENV.exists() else None,
        env_file_encoding="utf-8",
        extra="ignore",
    )

    ai_engine_host: str = Field(default="127.0.0.1")
    ai_engine_port: int = Field(default=8000, ge=1, le=65535)

    # Global shortcut or per-capability provider selection
    ai_provider_mode: Literal["mock", "cloud", "local"] = Field(default="mock")
    llm_provider: str = Field(default="mock")
    stt_provider: str = Field(default="mock")
    tts_provider: str = Field(default="mock")

    # Service-to-service JWT authentication (Java <-> Python)
    internal_service_jwt_secret: str = Field(default="CHANGE_ME_INTERNAL_SERVICE_SECRET", min_length=16)
    internal_service_jwt_issuer: str = Field(default="nova-aiot-backend")

    # Cloud provider settings (only used if explicitly configured)
    gemini_api_key: str = Field(default="")
    gemini_model: str = Field(default="gemini-2.5-flash")
    openai_api_key: str = Field(default="")
    openai_model: str = Field(default="gpt-4o-mini")

    # Local CPU STT settings
    local_whisper_model: str = Field(default="tiny")
    local_compute_profile: Literal["cpu", "cuda"] = Field(default="cpu")
    local_whisper_compute_type: str = Field(default="int8")

    # Bounded concurrency, timeouts, and audio/prompt guardrails
    ai_request_timeout_seconds: float = Field(default=20.0, gt=0.5, le=120.0)
    ai_max_concurrent_requests: int = Field(default=8, ge=1, le=64)
    ai_max_audio_bytes: int = Field(default=1_048_576, ge=1024)
    ai_max_audio_seconds: float = Field(default=30.0, gt=0.5, le=60.0)
    ai_max_history_messages: int = Field(default=12, ge=1, le=50)
    ai_max_tool_calls_per_turn: int = Field(default=3, ge=1, le=10)

    def effective_llm_provider(self) -> str:
        if self.llm_provider != "mock":
            return self.llm_provider
        if self.ai_provider_mode == "cloud":
            return "gemini" if self.gemini_api_key else "openai"
        return "mock"

    def effective_stt_provider(self) -> str:
        if self.stt_provider != "mock":
            return self.stt_provider
        if self.ai_provider_mode == "local":
            return "faster-whisper"
        return "mock"

    def effective_tts_provider(self) -> str:
        if self.tts_provider != "mock":
            return self.tts_provider
        return "mock"


@lru_cache
def get_settings() -> Settings:
    return Settings()
