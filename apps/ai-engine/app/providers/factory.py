"""Provider registry and factory supporting independent LLM / STT / TTS selection."""

from __future__ import annotations

from functools import lru_cache

from app.core.config import Settings, get_settings
from app.core.exceptions import ProblemException
from app.providers.base.interfaces import LLMProvider, STTProvider, TTSProvider
from app.providers.llm.cloud_adapters import GeminiLLMProvider, OpenAILLMProvider
from app.providers.mock.providers import MockLLMProvider, MockSTTProvider, MockTTSProvider
from app.providers.stt.local_whisper import FasterWhisperSTTProvider
from app.providers.tts.google_cloud_tts import GoogleCloudTTSProvider
from app.providers.tts.piper_tts import PiperVietnameseTTSProvider


class ProviderRegistry:
    def __init__(self, settings: Settings) -> None:
        self._settings = settings
        self._llm: LLMProvider | None = None
        self._stt: STTProvider | None = None
        self._tts: TTSProvider | None = None

    def get_llm(self) -> LLMProvider:
        if self._llm is None:
            name = self._settings.effective_llm_provider().lower()
            if name == "mock":
                self._llm = MockLLMProvider()
            elif name == "gemini":
                self._llm = GeminiLLMProvider(
                    self._settings.gemini_api_key,
                    self._settings.gemini_model,
                    self._settings.llm_timeout_seconds,
                )
            elif name == "openai":
                self._llm = OpenAILLMProvider(
                    self._settings.openai_api_key,
                    self._settings.openai_model,
                    self._settings.llm_timeout_seconds,
                )
            else:
                raise ProblemException(
                    400,
                    "UNKNOWN_LLM_PROVIDER",
                    "Unknown LLM Provider",
                    f"Unsupported LLM provider: {name}",
                )
        return self._llm

    def get_stt(self) -> STTProvider:
        if self._stt is None:
            name = self._settings.effective_stt_provider().lower()
            if name == "mock":
                self._stt = MockSTTProvider()
            elif name == "faster-whisper":
                self._stt = FasterWhisperSTTProvider(
                    model_size=self._settings.local_whisper_model,
                    device=self._settings.local_compute_profile,
                    compute_type=self._settings.local_whisper_compute_type,
                    cache_dir=self._settings.local_model_cache_dir,
                    allow_download=self._settings.allow_inference_model_download,
                    silence_rms_threshold=self._settings.local_whisper_silence_rms_threshold,
                    max_concurrency=self._settings.local_stt_max_concurrency,
                    timeout_s=self._settings.stt_timeout_seconds,
                )
            else:
                raise ProblemException(
                    400,
                    "UNKNOWN_STT_PROVIDER",
                    "Unknown STT Provider",
                    f"Unsupported STT provider: {name}",
                )
        return self._stt

    def get_tts(self) -> TTSProvider:
        if self._tts is None:
            name = self._settings.effective_tts_provider().lower()
            if name == "mock":
                self._tts = MockTTSProvider()
            elif name == "piper":
                self._tts = PiperVietnameseTTSProvider(
                    model_path=self._settings.resolved_piper_model_path(),
                    voice_name=self._settings.piper_voice_model,
                    timeout_s=self._settings.tts_timeout_seconds,
                )
            elif name == "google-cloud-tts":
                self._tts = GoogleCloudTTSProvider(
                    api_key=self._settings.google_cloud_tts_api_key,
                    voice_name=self._settings.google_cloud_tts_voice,
                    timeout_s=self._settings.tts_timeout_seconds,
                )
            else:
                raise ProblemException(
                    400,
                    "UNKNOWN_TTS_PROVIDER",
                    "Unknown TTS Provider",
                    f"Unsupported TTS provider: {name}",
                )
        return self._tts


@lru_cache
def get_provider_registry() -> ProviderRegistry:
    return ProviderRegistry(get_settings())
