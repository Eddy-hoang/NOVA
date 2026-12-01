"""Local Vietnamese Piper ONNX TTS adapter with in-memory 16kHz mono WAV normalization."""

from __future__ import annotations

import asyncio
import io
import threading
import time
import wave
from pathlib import Path
from typing import Any

import numpy as np

from app.core.exceptions import ProblemException
from app.providers.base.interfaces import TTSProvider, TTSResult


def resample_pcm16_mono(pcm_bytes: bytes, src_rate: int, dst_rate: int) -> bytes:
    """Resample mono int16 PCM bytes using NumPy linear interpolation when rates differ."""
    if src_rate == dst_rate or not pcm_bytes:
        return pcm_bytes
    samples = np.frombuffer(pcm_bytes, dtype=np.int16).astype(np.float32)
    if samples.size == 0:
        return pcm_bytes
    new_len = max(1, int(round(samples.size * dst_rate / src_rate)))
    x_old = np.linspace(0.0, 1.0, num=samples.size, endpoint=False)
    x_new = np.linspace(0.0, 1.0, num=new_len, endpoint=False)
    resampled = np.interp(x_new, x_old, samples)
    return np.clip(np.rint(resampled), -32768, 32767).astype(np.int16).tobytes()


class PiperVietnameseTTSProvider(TTSProvider):
    """Offline Vietnamese ONNX TTS via piper-tts; lazy-loads model & normalizes to 16kHz WAV."""

    def __init__(
        self,
        *,
        model_path: str | Path,
        voice_name: str = "vi_VN-vais1000-medium",
        timeout_s: float = 20.0,
    ) -> None:
        self._model_path = Path(model_path)
        self._voice_name = voice_name
        self._timeout_s = timeout_s
        self._load_lock = threading.Lock()
        self._semaphore = asyncio.Semaphore(1)
        self._voice: Any | None = None

    def _get_or_load_voice(self) -> Any:
        if self._voice is not None:
            return self._voice
        with self._load_lock:
            if self._voice is not None:
                return self._voice
            try:
                from piper import PiperVoice  # type: ignore
            except ImportError as exc:
                raise ProblemException(
                    status_code=503,
                    error_code="LOCAL_TTS_NOT_INSTALLED",
                    title="Local TTS Dependency Missing",
                    detail="piper-tts is not installed. Run scripts/ai-engine-setup.ps1 -Extras local-speech.",
                    problem_type="service-unavailable",
                ) from exc

            config_path = Path(f"{self._model_path}.json")
            if not self._model_path.exists() or not config_path.exists():
                raise ProblemException(
                    status_code=503,
                    error_code="LOCAL_TTS_MODEL_MISSING",
                    title="Local Vietnamese TTS Model Missing",
                    detail=(
                        f"Missing Piper ONNX model or config at '{self._model_path}' (.json). "
                        "Place a licensed vi_VN Piper model there or configure TTS_PROVIDER=google-cloud-tts."
                    ),
                    problem_type="service-unavailable",
                )
            try:
                self._voice = PiperVoice.load(str(self._model_path))
            except Exception as exc:
                raise ProblemException(
                    status_code=503,
                    error_code="LOCAL_TTS_LOAD_FAILED",
                    title="Local TTS Load Failed",
                    detail=f"Failed to load Piper voice '{self._voice_name}': {exc.__class__.__name__}.",
                    problem_type="service-unavailable",
                ) from exc
            return self._voice

    async def synthesize(
        self,
        *,
        text: str,
        language: str,
        target_sample_rate_hz: int = 16000,
        emotion: str | None = None,
    ) -> TTSResult:
        t0 = time.perf_counter()

        def _run_sync() -> tuple[bytes, int]:
            voice = self._get_or_load_voice()
            raw_buf = io.BytesIO()
            with wave.open(raw_buf, "wb") as wf:
                voice.synthesize_wav(text, wf, set_wav_format=True)
            raw_buf.seek(0)
            with wave.open(raw_buf, "rb") as rf:
                src_rate = rf.getframerate()
                src_channels = rf.getnchannels()
                src_pcm = rf.readframes(rf.getnframes())

            if src_channels > 1:
                arr = np.frombuffer(src_pcm, dtype=np.int16).reshape(-1, src_channels)
                mono_pcm = arr.mean(axis=1).astype(np.int16).tobytes()
            else:
                mono_pcm = src_pcm

            normalized_pcm = resample_pcm16_mono(mono_pcm, src_rate, target_sample_rate_hz)
            out_buf = io.BytesIO()
            with wave.open(out_buf, "wb") as out_wf:
                out_wf.setnchannels(1)
                out_wf.setsampwidth(2)
                out_wf.setframerate(target_sample_rate_hz)
                out_wf.writeframes(normalized_pcm)

            duration_ms = max(
                1, int((len(normalized_pcm) / 2 / max(1, target_sample_rate_hz)) * 1000)
            )
            return out_buf.getvalue(), duration_ms

        async with self._semaphore:
            try:
                wav_bytes, duration_ms = await asyncio.wait_for(
                    asyncio.to_thread(_run_sync), timeout=self._timeout_s
                )
            except asyncio.TimeoutError as exc:
                raise ProblemException(
                    status_code=504,
                    error_code="LOCAL_TTS_TIMEOUT",
                    title="Local TTS Timeout",
                    detail=f"Piper synthesis exceeded {self._timeout_s}s.",
                    problem_type="gateway-timeout",
                ) from exc

        return TTSResult(
            audio_bytes=wav_bytes,
            sample_rate_hz=target_sample_rate_hz,
            audio_format="WAV",
            channels=1,
            content_type="audio/wav",
            duration_ms=duration_ms,
            provider=f"piper:{self._voice_name}",
            simulated=False,
            latency_ms=int((time.perf_counter() - t0) * 1000),
        )
