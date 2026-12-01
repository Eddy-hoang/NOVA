"""Lazy-loaded CPU INT8 faster-whisper STT adapter (optional local-speech extra)."""

from __future__ import annotations

import asyncio
import time
from typing import Any

import numpy as np

from app.core.exceptions import ProblemException
from app.providers.base.interfaces import STTProvider, STTResult


class FasterWhisperSTTProvider(STTProvider):
    """Local CPU INT8 STT provider; loads model lazily only on first transcription call."""

    def __init__(self, model_size: str = "tiny", device: str = "cpu", compute_type: str = "int8") -> None:
        self._model_size = model_size
        self._device = device
        self._compute_type = compute_type
        self._model: Any | None = None

    def _get_or_load_model(self) -> Any:
        if self._model is not None:
            return self._model
        try:
            from faster_whisper import WhisperModel  # type: ignore
        except ImportError as exc:
            raise ProblemException(
                status_code=503,
                error_code="LOCAL_STT_NOT_INSTALLED",
                title="Local STT Dependency Missing",
                detail="faster-whisper is not installed. Install optional extra [local-speech] or use STT_PROVIDER=mock.",
                problem_type="service-unavailable",
            ) from exc
        self._model = WhisperModel(
            self._model_size,
            device=self._device,
            compute_type=self._compute_type,
            local_files_only=True,
        )
        return self._model

    async def transcribe(
        self,
        *,
        pcm_s16le_16khz: bytes,
        language_hint: str,
        mock_hint: str | None = None,
    ) -> STTResult:
        t0 = time.perf_counter()
        audio_float32 = np.frombuffer(pcm_s16le_16khz, dtype=np.int16).astype(np.float32) / 32768.0

        def _run_sync() -> str:
            model = self._get_or_load_model()
            segments, _info = model.transcribe(audio_float32, language=language_hint or "vi", vad_filter=False)
            return " ".join(seg.text.strip() for seg in segments).strip()

        text = await asyncio.to_thread(_run_sync)
        return STTResult(
            text=text,
            confidence=0.9,
            provider=f"faster-whisper:{self._model_size}-{self._compute_type}",
            simulated=False,
            latency_ms=int((time.perf_counter() - t0) * 1000),
        )
