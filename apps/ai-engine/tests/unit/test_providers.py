"""Provider abstraction, Mock providers, and cloud unconfigured safety tests."""

from __future__ import annotations

import io
import wave

import pytest

from app.core.config import Settings
from app.core.exceptions import ProblemException
from app.providers.factory import ProviderRegistry
from app.providers.mock.providers import MockLLMProvider, MockSTTProvider, MockTTSProvider


@pytest.mark.asyncio
async def test_mock_stt_and_tts_generate_valid_audio_and_metadata() -> None:
    tts = MockTTSProvider()
    tts_res = await tts.synthesize(text="Đã bật đèn học thành công", language="vi", emotion="SPEAKING")
    assert tts_res.simulated is True
    assert tts_res.provider == "mock-tts"
    with wave.open(io.BytesIO(tts_res.audio_bytes), "rb") as wf:
        assert wf.getframerate() == 16000
        assert wf.getnchannels() == 1
        assert wf.getsampwidth() == 2

    stt = MockSTTProvider()
    stt_res = await stt.transcribe(pcm_s16le_16khz=b"\x00\x01" * 8000, language_hint="vi")
    assert stt_res.simulated is True
    assert "bật đèn học" in stt_res.text


@pytest.mark.asyncio
async def test_mock_llm_intent_and_timeout_simulation() -> None:
    llm = MockLLMProvider()
    res = await llm.generate_turn(
        system_prompt="sys",
        user_text="NOVA ơi bật đèn học",
        history=[],
        allowed_devices=[{"deviceId": "22222222-2222-4222-8222-222222222222", "name": "Study Light", "deviceType": "LIGHT", "currentState": {}}],
        allowed_robots=[],
        allowed_tools=[],
    )
    assert res.simulated is True
    assert len(res.proposed_tools) == 1
    assert res.proposed_tools[0]["toolName"] == "iot.set_power"
    assert res.proposed_tools[0]["arguments"]["power"] is True

    with pytest.raises(ProblemException) as exc:
        await llm.generate_turn(
            system_prompt="sys",
            user_text="[SIMULATE_TIMEOUT] hello",
            history=[],
            allowed_devices=[],
            allowed_robots=[],
            allowed_tools=[],
        )
    assert exc.value.status_code == 504


def test_cloud_provider_requires_explicit_key_without_mock_fallback() -> None:
    settings = Settings(llm_provider="gemini", gemini_api_key="")
    registry = ProviderRegistry(settings)
    with pytest.raises(ProblemException) as exc:
        registry.get_llm()
    assert exc.value.status_code == 503
    assert exc.value.error_code == "AI_PROVIDER_UNCONFIGURED"
