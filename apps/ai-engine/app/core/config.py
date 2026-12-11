"""Configuration management for NOVA AI Engine."""

from __future__ import annotations

import importlib.util
from functools import lru_cache
from pathlib import Path
from typing import Any, Literal

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict

_REPO_ROOT = Path(__file__).resolve().parents[4]
_ROOT_ENV = _REPO_ROOT / ".env"
_DEFAULT_MODEL_CACHE_DIR = _REPO_ROOT / "apps" / "ai-engine" / ".models"


def _is_secret_configured(val: str) -> bool:
    return bool(val and not val.startswith("CHANGE_ME"))


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=str(_ROOT_ENV) if _ROOT_ENV.exists() else None,
        env_file_encoding="utf-8",
        extra="ignore",
    )

    ai_engine_host: str = Field(default="127.0.0.1")
    ai_engine_port: int = Field(default=8000, ge=1, le=65535)

    # Global shortcut or per-capability provider selection (never auto-falls back to mock)
    ai_provider_mode: Literal["mock", "hybrid", "cloud", "local"] = Field(default="mock")
    llm_provider: str = Field(default="")
    stt_provider: str = Field(default="")
    tts_provider: str = Field(default="")
    allow_mock_fallback: bool = Field(default=False)

    # Service-to-service JWT authentication (Java <-> Python)
    internal_service_jwt_secret: str = Field(
        default="CHANGE_ME_INTERNAL_SERVICE_SECRET", min_length=16
    )
    internal_service_jwt_issuer: str = Field(default="nova-aiot-backend")
    internal_service_jwt_audience: str = Field(default="nova-ai-engine")

    # Cloud LLM settings (only invoked when configured)
    gemini_api_key: str = Field(default="")
    gemini_model: str = Field(default="gemini-3.5-flash-lite")
    openai_api_key: str = Field(default="")
    openai_model: str = Field(default="gpt-4o-mini")

    # Local CPU STT settings
    local_whisper_model: str = Field(default="tiny")
    local_compute_profile: Literal["cpu", "cuda"] = Field(default="cpu")
    local_whisper_compute_type: str = Field(default="int8")
    local_whisper_silence_rms_threshold: float = Field(default=0.003, ge=0.0, le=0.5)
    local_stt_max_concurrency: int = Field(default=1, ge=1, le=8)
    local_model_cache_dir: str = Field(default=str(_DEFAULT_MODEL_CACHE_DIR))
    allow_inference_model_download: bool = Field(default=False)

    # Real Vietnamese TTS settings (Piper local ONNX or Google Cloud TTS)
    piper_voice_model: str = Field(default="vi_VN-vais1000-medium")
    piper_voice_path: str = Field(default="")
    google_cloud_tts_api_key: str = Field(default="")
    google_cloud_tts_voice: str = Field(default="vi-VN-Neural2-A")

    # Bounded concurrency, per-capability timeouts, and audio/prompt guardrails
    ai_request_timeout_seconds: float = Field(default=35.0, gt=0.5, le=120.0)
    stt_timeout_seconds: float = Field(default=35.0, gt=0.5, le=120.0)
    llm_timeout_seconds: float = Field(default=35.0, gt=0.5, le=120.0)
    tts_timeout_seconds: float = Field(default=30.0, gt=0.5, le=120.0)
    ai_max_concurrent_requests: int = Field(default=8, ge=1, le=64)
    ai_max_http_body_bytes: int = Field(default=2_097_152, ge=4096)
    ai_max_audio_bytes: int = Field(default=1_048_576, ge=1024)
    ai_max_audio_seconds: float = Field(default=30.0, gt=0.5, le=60.0)
    ai_max_history_messages: int = Field(default=12, ge=1, le=50)
    ai_max_tool_calls_per_turn: int = Field(default=3, ge=1, le=10)

    # Phase 8: tenant-isolated RAG (schema `ai`), Vision/OCR, AI Tutor / Quiz / Flashcards.
    # AI_DATABASE_URL must use the runtime role nova_ai_app (never a superuser).
    # Empty => deterministic in-memory tenant-isolated vector store.
    ai_database_url: str = Field(default="")
    ai_rag_allow_memory_fallback: bool = Field(default=True)
    embedding_provider: str = Field(default="")  # "" / "hash" (offline, 64-dim) | "gemini"
    gemini_embedding_model: str = Field(default="gemini-embedding-001")
    vision_provider: str = Field(default="")  # "" => follows LLM provider (mock | gemini)
    gemini_vision_model: str = Field(default="")  # "" => gemini_model
    rag_chunk_max_chars: int = Field(default=800, ge=100, le=4000)
    rag_chunk_overlap_chars: int = Field(default=120, ge=0, le=1000)
    rag_min_score: float = Field(default=0.12, ge=0.0, le=1.0)
    ai_max_image_bytes: int = Field(default=4_194_304, ge=1024)

    def effective_vision_provider(self) -> str:
        explicit = self.vision_provider.strip().lower()
        return explicit or self.effective_llm_provider()

    def effective_embedding_provider(self) -> str:
        return self.embedding_provider.strip().lower() or "hash"

    def effective_llm_provider(self) -> str:
        explicit = self.llm_provider.strip().lower()
        if explicit:
            return explicit
        if self.ai_provider_mode in ("cloud", "hybrid"):
            if _is_secret_configured(self.openai_api_key) and not _is_secret_configured(
                self.gemini_api_key
            ):
                return "openai"
            return "gemini"
        return "mock"

    def effective_stt_provider(self) -> str:
        explicit = self.stt_provider.strip().lower()
        if explicit:
            return explicit
        if self.ai_provider_mode in ("local", "hybrid"):
            return "faster-whisper"
        return "mock"

    def effective_tts_provider(self) -> str:
        explicit = self.tts_provider.strip().lower()
        if explicit:
            return explicit
        if self.ai_provider_mode in ("local", "hybrid"):
            return "piper"
        if self.ai_provider_mode == "cloud":
            return "google-cloud-tts"
        return "mock"

    def resolved_piper_model_path(self) -> Path:
        if self.piper_voice_path.strip():
            return Path(self.piper_voice_path.strip())
        return Path(self.local_model_cache_dir) / "piper" / f"{self.piper_voice_model}.onnx"

    def has_local_whisper_model(self) -> bool:
        cache = Path(self.local_model_cache_dir) / "whisper"
        if not cache.exists():
            return False
        return any(cache.rglob("model.bin"))

    def readiness_report(self) -> tuple[Literal["UP", "DEGRADED"], dict[str, dict[str, Any]]]:
        llm = self.effective_llm_provider()
        stt = self.effective_stt_provider()
        tts = self.effective_tts_provider()

        caps: dict[str, dict[str, Any]] = {}

        if llm == "mock":
            caps["llm"] = {"provider": "mock", "ready": True, "simulated": True}
        elif llm == "gemini":
            ok = _is_secret_configured(self.gemini_api_key)
            caps["llm"] = {
                "provider": f"gemini:{self.gemini_model}",
                "ready": ok,
                "simulated": False,
                "reason": None if ok else "GEMINI_API_KEY_MISSING",
            }
        elif llm == "openai":
            ok = _is_secret_configured(self.openai_api_key)
            caps["llm"] = {
                "provider": f"openai:{self.openai_model}",
                "ready": ok,
                "simulated": False,
                "reason": None if ok else "OPENAI_API_KEY_MISSING",
            }
        else:
            caps["llm"] = {"provider": llm, "ready": False, "simulated": False, "reason": "UNKNOWN_PROVIDER"}

        if stt == "mock":
            caps["stt"] = {"provider": "mock", "ready": True, "simulated": True}
        elif stt == "faster-whisper":
            installed = importlib.util.find_spec("faster_whisper") is not None
            has_model = self.has_local_whisper_model() or self.allow_inference_model_download
            ready = installed and has_model
            reason = None
            if not installed:
                reason = "FASTER_WHISPER_NOT_INSTALLED"
            elif not has_model:
                reason = "LOCAL_STT_MODEL_MISSING"
            caps["stt"] = {
                "provider": f"faster-whisper:{self.local_whisper_model}",
                "ready": ready,
                "simulated": False,
                "reason": reason,
            }
        else:
            caps["stt"] = {"provider": stt, "ready": False, "simulated": False, "reason": "UNKNOWN_PROVIDER"}

        if tts == "mock":
            caps["tts"] = {"provider": "mock", "ready": True, "simulated": True}
        elif tts == "piper":
            installed = importlib.util.find_spec("piper") is not None
            onnx_path = self.resolved_piper_model_path()
            has_model = onnx_path.exists() and Path(f"{onnx_path}.json").exists()
            ready = installed and has_model
            reason = None
            if not installed:
                reason = "PIPER_TTS_NOT_INSTALLED"
            elif not has_model:
                reason = "LOCAL_TTS_MODEL_MISSING"
            caps["tts"] = {
                "provider": f"piper:{self.piper_voice_model}",
                "ready": ready,
                "simulated": False,
                "reason": reason,
            }
        elif tts == "google-cloud-tts":
            ok = _is_secret_configured(self.google_cloud_tts_api_key)
            caps["tts"] = {
                "provider": f"google-cloud-tts:{self.google_cloud_tts_voice}",
                "ready": ok,
                "simulated": False,
                "reason": None if ok else "GOOGLE_CLOUD_TTS_API_KEY_MISSING",
            }
        else:
            caps["tts"] = {"provider": tts, "ready": False, "simulated": False, "reason": "UNKNOWN_PROVIDER"}

        status: Literal["UP", "DEGRADED"] = (
            "UP" if all(c["ready"] for c in caps.values()) else "DEGRADED"
        )
        return status, caps


@lru_cache
def get_settings() -> Settings:
    return Settings()
