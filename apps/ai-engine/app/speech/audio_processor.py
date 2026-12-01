"""In-memory Phase A audio validation & preprocessing (16kHz mono PCM_S16LE / WAV, zero disk retention)."""

from __future__ import annotations

import base64
import binascii
import io
import math
import wave
from dataclasses import dataclass

from app.core.exceptions import ProblemException


@dataclass(frozen=True)
class ValidatedAudio:
    pcm_s16le_16khz: bytes
    duration_ms: int
    sample_rate_hz: int
    channels: int


def decode_and_validate_audio(
    *,
    audio_base64: str,
    audio_format: str,
    expected_sample_rate_hz: int = 16000,
    max_bytes: int = 1_048_576,
    max_seconds: float = 30.0,
) -> ValidatedAudio:
    stripped_b64 = audio_base64.strip()
    max_b64_chars = math.ceil(max_bytes * 4 / 3) + 64
    if len(stripped_b64) > max_b64_chars:
        raise ProblemException(
            status_code=400,
            error_code="AUDIO_BUFFER_OVERFLOW",
            title="Audio Payload Too Large",
            detail=f"Encoded base64 length ({len(stripped_b64)}) exceeds limit ({max_b64_chars} chars).",
            problem_type="bad-request",
        )

    try:
        raw = base64.b64decode(stripped_b64, validate=True)
    except (binascii.Error, ValueError) as exc:
        raise ProblemException(
            status_code=400,
            error_code="AUDIO_INVALID_BASE64",
            title="Invalid Audio Payload",
            detail="audioBase64 is not valid base64.",
            problem_type="bad-request",
        ) from exc

    if not raw:
        raise ProblemException(400, "AUDIO_EMPTY", "Empty Audio Payload", "Audio payload is empty.", "bad-request")

    if len(raw) > max_bytes:
        raise ProblemException(
            status_code=400,
            error_code="AUDIO_BUFFER_OVERFLOW",
            title="Audio Payload Too Large",
            detail=f"Audio exceeds limit of {max_bytes} bytes.",
            problem_type="bad-request",
        )

    if audio_format == "WAV":
        try:
            with wave.open(io.BytesIO(raw), "rb") as wf:
                channels = wf.getnchannels()
                sample_width = wf.getsampwidth()
                sample_rate = wf.getframerate()
                pcm = wf.readframes(wf.getnframes())
        except (wave.Error, EOFError) as exc:
            raise ProblemException(
                status_code=400,
                error_code="AUDIO_CORRUPT_WAV",
                title="Corrupt WAV Audio",
                detail=f"Failed to parse WAV header: {exc}",
                problem_type="bad-request",
            ) from exc

        if channels != 1 or sample_width != 2 or sample_rate != expected_sample_rate_hz:
            raise ProblemException(
                status_code=400,
                error_code="AUDIO_UNSUPPORTED_FORMAT",
                title="Unsupported WAV Format",
                detail=(
                    f"Expected mono 16-bit {expected_sample_rate_hz}Hz WAV, "
                    f"got channels={channels}, width={sample_width*8}bit, rate={sample_rate}Hz."
                ),
                problem_type="bad-request",
            )
    elif audio_format == "PCM_S16LE":
        if len(raw) % 2 != 0:
            raise ProblemException(
                status_code=400,
                error_code="AUDIO_INVALID_PCM",
                title="Invalid PCM Payload",
                detail="PCM_S16LE byte length must be even.",
                problem_type="bad-request",
            )
        pcm = raw
    else:
        raise ProblemException(
            status_code=400,
            error_code="AUDIO_UNSUPPORTED_FORMAT",
            title="Unsupported Audio Format",
            detail=f"Unsupported audio format: {audio_format}",
            problem_type="bad-request",
        )

    if len(pcm) < 320:  # < 10 ms at 16kHz 16-bit mono
        raise ProblemException(400, "AUDIO_TOO_SHORT", "Audio Too Short", "Audio duration is too short (<10ms).", "bad-request")

    duration_s = len(pcm) / (expected_sample_rate_hz * 2)
    if duration_s > max_seconds:
        raise ProblemException(
            status_code=400,
            error_code="AUDIO_DURATION_EXCEEDED",
            title="Audio Too Long",
            detail=f"Audio duration {duration_s:.2f}s exceeds limit of {max_seconds}s.",
            problem_type="bad-request",
        )

    return ValidatedAudio(
        pcm_s16le_16khz=pcm,
        duration_ms=int(duration_s * 1000),
        sample_rate_hz=expected_sample_rate_hz,
        channels=1,
    )
