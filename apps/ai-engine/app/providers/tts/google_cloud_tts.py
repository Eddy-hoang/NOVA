"""Google Cloud Text-to-Speech v1 REST adapter (Vietnamese Neural2 / Standard WAV 16kHz)."""

from __future__ import annotations

import base64
import io
import time
import wave

import httpx

from app.core.exceptions import ProblemException
from app.providers.base.interfaces import TTSProvider, TTSResult


class GoogleCloudTTSProvider(TTSProvider):
    """Synthesizes Vietnamese speech via Google Cloud TTS LINEAR16 API (no silent fallback)."""

    def __init__(
        self,
        api_key: str,
        voice_name: str = "vi-VN-Neural2-A",
        timeout_s: float = 20.0,
        transport: httpx.AsyncBaseTransport | None = None,
    ) -> None:
        if not api_key or api_key.startswith("CHANGE_ME"):
            raise ProblemException(
                status_code=503,
                error_code="AI_PROVIDER_UNCONFIGURED",
                title="Cloud TTS Provider Not Configured",
                detail=(
                    "GOOGLE_CLOUD_TTS_API_KEY is missing. "
                    "Configure it or switch to TTS_PROVIDER=piper / TTS_PROVIDER=mock."
                ),
                problem_type="service-unavailable",
            )
        self._api_key = api_key
        self._voice_name = voice_name
        self._timeout_s = timeout_s
        self._transport = transport

    async def synthesize(
        self,
        *,
        text: str,
        language: str,
        target_sample_rate_hz: int = 16000,
        emotion: str | None = None,
    ) -> TTSResult:
        t0 = time.perf_counter()
        lang_code = "vi-VN" if language.lower().startswith("vi") else "en-US"
        payload = {
            "input": {"text": text},
            "voice": {"languageCode": lang_code, "name": self._voice_name},
            "audioConfig": {
                "audioEncoding": "LINEAR16",
                "sampleRateHertz": target_sample_rate_hz,
            },
        }
        try:
            async with httpx.AsyncClient(timeout=self._timeout_s, transport=self._transport) as client:
                resp = await client.post(
                    "https://texttospeech.googleapis.com/v1/text:synthesize",
                    headers={"X-Goog-Api-Key": self._api_key},
                    json=payload,
                )
                resp.raise_for_status()
                data = resp.json()
        except httpx.TimeoutException as exc:
            raise ProblemException(
                504,
                "AI_PROVIDER_TIMEOUT",
                "TTS Provider Timeout",
                "Google Cloud TTS API timed out.",
                "gateway-timeout",
            ) from exc
        except httpx.HTTPStatusError as exc:
            code = exc.response.status_code
            if code in (401, 403):
                raise ProblemException(
                    502,
                    "AI_PROVIDER_AUTH_FAILED",
                    "TTS Authentication Failed",
                    f"Google Cloud TTS rejected credentials (HTTP {code}).",
                    "bad-gateway",
                ) from exc
            if code == 429:
                raise ProblemException(
                    429,
                    "AI_PROVIDER_RATE_LIMITED",
                    "TTS Rate Limited",
                    "Google Cloud TTS quota/rate limit exceeded (HTTP 429).",
                    "rate-limited",
                ) from exc
            raise ProblemException(
                503,
                "AI_PROVIDER_UNAVAILABLE",
                "TTS Provider Unavailable",
                f"Google Cloud TTS returned HTTP {code}.",
                "service-unavailable",
            ) from exc
        except httpx.RequestError as exc:
            raise ProblemException(
                503,
                "AI_PROVIDER_UNAVAILABLE",
                "TTS Provider Unavailable",
                f"Unable to reach Google Cloud TTS: {exc.__class__.__name__}.",
                "service-unavailable",
            ) from exc

        audio_b64 = data.get("audioContent")
        if not audio_b64:
            raise ProblemException(
                502,
                "AI_PROVIDER_EMPTY_RESPONSE",
                "Empty TTS Response",
                "Google Cloud TTS returned empty audioContent.",
                "bad-gateway",
            )

        raw_bytes = base64.b64decode(audio_b64)
        # Google LINEAR16 includes RIFF/WAVE header; validate & normalize duration cleanly
        if raw_bytes[:4] == b"RIFF":
            wav_bytes = raw_bytes
            with wave.open(io.BytesIO(wav_bytes), "rb") as wf:
                n_frames = wf.getnframes()
                rate = wf.getframerate()
                channels = wf.getnchannels()
                duration_ms = max(1, int((n_frames / max(1, rate)) * 1000))
        else:
            buf = io.BytesIO()
            with wave.open(buf, "wb") as wf:
                wf.setnchannels(1)
                wf.setsampwidth(2)
                wf.setframerate(target_sample_rate_hz)
                wf.writeframes(raw_bytes)
            wav_bytes = buf.getvalue()
            channels = 1
            rate = target_sample_rate_hz
            duration_ms = max(1, int((len(raw_bytes) / 2 / target_sample_rate_hz) * 1000))

        return TTSResult(
            audio_bytes=wav_bytes,
            sample_rate_hz=rate,
            audio_format="WAV",
            channels=channels,
            content_type="audio/wav",
            duration_ms=duration_ms,
            provider=f"google-cloud-tts:{self._voice_name}",
            simulated=False,
            latency_ms=int((time.perf_counter() - t0) * 1000),
        )
