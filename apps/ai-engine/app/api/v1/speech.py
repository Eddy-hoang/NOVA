"""Internal speech STT & TTS endpoints (/internal/v1/speech/*)."""

from __future__ import annotations

from fastapi import APIRouter, Depends

from app.core.config import Settings, get_settings
from app.core.security import verify_internal_service_auth
from app.providers.factory import ProviderRegistry, get_provider_registry
from app.schemas.speech import SttRequest, SttResponse, TtsRequest, TtsResponse
from app.speech.audio_processor import decode_and_validate_audio

router = APIRouter(prefix="/speech", tags=["Speech"], dependencies=[Depends(verify_internal_service_auth)])


@router.post("/stt", response_model=SttResponse)
async def transcribe_audio(
    req: SttRequest,
    settings: Settings = Depends(get_settings),
    registry: ProviderRegistry = Depends(get_provider_registry),
) -> SttResponse:
    validated = decode_and_validate_audio(
        audio_base64=req.audioBase64,
        audio_format=req.format,
        expected_sample_rate_hz=req.sampleRateHz,
        max_bytes=settings.ai_max_audio_bytes,
        max_seconds=settings.ai_max_audio_seconds,
    )
    stt = registry.get_stt()
    result = await stt.transcribe(
        pcm_s16le_16khz=validated.pcm_s16le_16khz,
        language_hint=req.languageHint,
        mock_hint=req.mockTranscriptHint,
    )
    return SttResponse(
        sessionId=req.sessionId,
        text=result.text,
        confidence=result.confidence,
        provider=result.provider,
        simulated=result.simulated,
        latencyMs=result.latency_ms,
    )


@router.post("/tts", response_model=TtsResponse)
async def synthesize_speech(
    req: TtsRequest,
    registry: ProviderRegistry = Depends(get_provider_registry),
) -> TtsResponse:
    import base64

    tts = registry.get_tts()
    result = await tts.synthesize(
        text=req.text,
        language=req.language,
        target_sample_rate_hz=req.targetSampleRateHz,
        emotion=req.emotion,
    )
    return TtsResponse(
        audioBase64=base64.b64encode(result.audio_bytes).decode("ascii"),
        sampleRateHz=result.sample_rate_hz,
        format=result.audio_format,  # type: ignore[arg-type]
        channels=result.channels,
        contentType=result.content_type,
        durationMs=result.duration_ms,
        provider=result.provider,
        simulated=result.simulated,
        latencyMs=result.latency_ms,
    )
