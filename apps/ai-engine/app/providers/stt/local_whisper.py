"""Lazy-loaded CPU INT8 faster-whisper STT adapter with silence detection & timeout guard."""

from __future__ import annotations

import asyncio
import inspect
import threading
import time
from pathlib import Path
from typing import Any

import numpy as np

from app.core.exceptions import ProblemException
from app.providers.base.interfaces import STTProvider, STTResult


class FasterWhisperSTTProvider(STTProvider):
    """Local CPU INT8 STT provider; loads model lazily with bounded concurrency."""

    def __init__(
        self,
        model_size: str = "tiny",
        device: str = "cpu",
        compute_type: str = "int8",
        cache_dir: str | None = None,
        allow_download: bool = False,
        silence_rms_threshold: float = 0.003,
        max_concurrency: int = 1,
        timeout_s: float = 25.0,
    ) -> None:
        self._model_size = model_size
        self._device = device
        self._compute_type = compute_type
        self._cache_dir = Path(cache_dir) / "whisper" if cache_dir else None
        self._allow_download = allow_download
        self._silence_rms_threshold = silence_rms_threshold
        self._timeout_s = timeout_s
        self._semaphore = asyncio.Semaphore(max(1, max_concurrency))
        self._load_lock = threading.Lock()
        self._model: Any | None = None

    def _get_or_load_model(self) -> Any:
        if self._model is not None:
            return self._model
        with self._load_lock:
            if self._model is not None:
                return self._model
            try:
                from faster_whisper import WhisperModel  # type: ignore
            except ImportError as exc:
                raise ProblemException(
                    status_code=503,
                    error_code="LOCAL_STT_NOT_INSTALLED",
                    title="Local STT Dependency Missing",
                    detail="faster-whisper is not installed. Run scripts/ai-engine-setup.ps1 -Extras local-speech.",
                    problem_type="service-unavailable",
                ) from exc

            download_root = None
            if self._cache_dir is not None:
                self._cache_dir.mkdir(parents=True, exist_ok=True)
                download_root = str(self._cache_dir)

            try:
                self._model = WhisperModel(
                    self._model_size,
                    device=self._device,
                    compute_type=self._compute_type,
                    download_root=download_root,
                    local_files_only=not self._allow_download,
                )
            except Exception as exc:
                raise ProblemException(
                    status_code=503,
                    error_code="LOCAL_STT_MODEL_MISSING",
                    title="Local STT Model Unavailable",
                    detail=(
                        f"Cannot load faster-whisper '{self._model_size}' locally "
                        f"(cache={download_root or 'default'}, allow_download={self._allow_download}): "
                        f"{exc.__class__.__name__}"
                    ),
                    problem_type="service-unavailable",
                ) from exc
            return self._model

    @staticmethod
    def _trim_silence(audio: np.ndarray, sample_rate: int = 16000) -> np.ndarray:
        """Trim leading/trailing silence above noise floor, keeping 200ms padding."""
        if audio.size < sample_rate // 2:
            return audio
        abs_audio = np.abs(audio)
        peak = float(np.max(abs_audio))
        if peak <= 0.0:
            return audio
        thresh = max(0.015, peak * 0.12)
        active = np.where(abs_audio >= thresh)[0]
        if active.size == 0:
            return audio
        pad = int(0.2 * sample_rate)
        start = max(0, int(active[0]) - pad)
        end = min(int(audio.size), int(active[-1]) + pad)
        if end - start < sample_rate // 4:
            return audio
        return audio[start:end]

    async def transcribe(
        self,
        *,
        pcm_s16le_16khz: bytes,
        language_hint: str,
        mock_hint: str | None = None,
    ) -> STTResult:
        t0 = time.perf_counter()
        audio_float32 = (
            np.frombuffer(pcm_s16le_16khz, dtype=np.int16).astype(np.float32) / 32768.0
        )
        if audio_float32.size == 0:
            return STTResult(
                text="",
                confidence=0.0,
                provider=f"faster-whisper:{self._model_size}-{self._compute_type}",
                simulated=False,
                latency_ms=0,
            )

        rms = float(np.sqrt(np.mean(audio_float32 * audio_float32)))
        if rms < self._silence_rms_threshold:
            return STTResult(
                text="",
                confidence=0.0,
                provider=f"faster-whisper:{self._model_size}-{self._compute_type}",
                simulated=False,
                latency_ms=int((time.perf_counter() - t0) * 1000),
            )

        trimmed = self._trim_silence(audio_float32)

        def _run_sync() -> tuple[str, float]:
            model = self._get_or_load_model()
            lang = language_hint or "vi"
            transcribe_kwargs: dict[str, Any] = {
                "language": lang,
                "vad_filter": False,
                "beam_size": 3,
            }
            sig = inspect.signature(model.transcribe)
            has_var_kw = any(
                p.kind == inspect.Parameter.VAR_KEYWORD for p in sig.parameters.values()
            )
            if has_var_kw or "condition_on_previous_text" in sig.parameters:
                transcribe_kwargs["condition_on_previous_text"] = False
            if has_var_kw or "no_speech_threshold" in sig.parameters:
                transcribe_kwargs["no_speech_threshold"] = 0.6
            if lang.lower().startswith("vi") and (has_var_kw or "initial_prompt" in sig.parameters):
                transcribe_kwargs["initial_prompt"] = (
                    "Xin chào NOVA. Bật đèn học, tắt đèn học, kiểm tra trạng thái robot, "
                    "đặt âm lượng, bắt đầu Pomodoro."
                )
            segments, _info = model.transcribe(trimmed, **transcribe_kwargs)
            collected = list(segments)
            text = " ".join(seg.text.strip() for seg in collected if seg.text).strip()
            return text, (0.92 if text else 0.0)

        async with self._semaphore:
            try:
                text, conf = await asyncio.wait_for(
                    asyncio.to_thread(_run_sync), timeout=self._timeout_s
                )
            except asyncio.TimeoutError as exc:
                raise ProblemException(
                    status_code=504,
                    error_code="LOCAL_STT_TIMEOUT",
                    title="Local STT Timeout",
                    detail=f"faster-whisper transcription exceeded {self._timeout_s}s.",
                    problem_type="gateway-timeout",
                ) from exc

        return STTResult(
            text=text,
            confidence=conf,
            provider=f"faster-whisper:{self._model_size}-{self._compute_type}",
            simulated=False,
            latency_ms=int((time.perf_counter() - t0) * 1000),
        )
