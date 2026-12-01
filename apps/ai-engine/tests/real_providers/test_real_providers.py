"""
Opt-in smoke tests for Real AI Providers (never run in default CI).
Run manually ONLY when real credentials/models are authorized:
  $env:NOVA_RUN_REAL_AI_TESTS="1"; apps/ai-engine/.venv/Scripts/pytest.exe -v apps/ai-engine/tests/real_providers
"""

from __future__ import annotations

import os
import struct
import pytest

from app.core.config import Settings
from app.providers.llm.cloud_adapters import GeminiLLMProvider, OpenAILLMProvider
from app.providers.stt.local_whisper import FasterWhisperSTTProvider
from app.providers.tts.google_cloud_tts import GoogleCloudTTSProvider
from app.providers.tts.piper_tts import PiperVietnameseTTSProvider

RUN_REAL = os.environ.get("NOVA_RUN_REAL_AI_TESTS") == "1"


@pytest.mark.skipif(not RUN_REAL, reason="Opt-in real AI tests disabled (set NOVA_RUN_REAL_AI_TESTS=1)")
@pytest.mark.asyncio
async def test_real_cloud_llm_if_configured() -> None:
    s = Settings()
    if s.gemini_api_key and not s.gemini_api_key.startswith("CHANGE_ME"):
        llm = GeminiLLMProvider(s.gemini_api_key, s.gemini_model, s.llm_timeout_seconds)
    elif s.openai_api_key and not s.openai_api_key.startswith("CHANGE_ME"):
        llm = OpenAILLMProvider(s.openai_api_key, s.openai_model, s.llm_timeout_seconds)
    else:
        pytest.skip("Neither GEMINI_API_KEY nor OPENAI_API_KEY configured.")

    res = await llm.generate_turn(
        system_prompt="You are NOVA.",
        user_text="Bật đèn học giúp tôi",
        history=[],
        allowed_devices=[{"deviceId": "11111111-1111-4111-8111-111111111111", "name": "Đèn học", "deviceType": "LIGHT"}],
        allowed_robots=[],
        allowed_tools=[{"name": "iot.set_power", "description": "Toggle device power", "parameters": {"type": "object", "properties": {"deviceId": {"type": "string"}, "power": {"type": "boolean"}}, "required": ["deviceId", "power"]}}],
    )
    assert res.simulated is False
    assert res.latency_ms >= 0


@pytest.mark.skipif(not RUN_REAL, reason="Opt-in real AI tests disabled (set NOVA_RUN_REAL_AI_TESTS=1)")
@pytest.mark.asyncio
async def test_real_local_whisper_if_model_present() -> None:
    s = Settings()
    if not s.has_local_whisper_model():
        pytest.skip(f"Local Whisper model not present in {s.local_model_cache_dir}/whisper")
    stt = FasterWhisperSTTProvider(
        model_size=s.local_whisper_model,
        device=s.local_compute_profile,
        compute_type=s.local_whisper_compute_type,
        cache_dir=s.local_model_cache_dir,
        allow_download=False,
    )
    pcm = struct.pack("<" + "h" * 8000, *([0] * 8000))
    res = await stt.transcribe(pcm_s16le_16khz=pcm, language_hint="vi")
    assert res.simulated is False


@pytest.mark.skipif(not RUN_REAL, reason="Opt-in real AI tests disabled (set NOVA_RUN_REAL_AI_TESTS=1)")
@pytest.mark.asyncio
async def test_real_vietnamese_tts_if_configured() -> None:
    s = Settings()
    onnx_path = s.resolved_piper_model_path()
    if onnx_path.exists():
        tts = PiperVietnameseTTSProvider(model_path=onnx_path, voice_name=s.piper_voice_model)
    elif s.google_cloud_tts_api_key and not s.google_cloud_tts_api_key.startswith("CHANGE_ME"):
        tts = GoogleCloudTTSProvider(s.google_cloud_tts_api_key, s.google_cloud_tts_voice)
    else:
        pytest.skip("Neither Piper ONNX model nor GOOGLE_CLOUD_TTS_API_KEY configured.")

    res = await tts.synthesize(text="Xin chào Minh, mình đã bật đèn học.", language="vi")
    assert res.simulated is False
    assert len(res.audio_bytes) > 44
