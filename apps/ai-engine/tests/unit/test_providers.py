"""Provider abstraction, Mock providers, Cloud/Local adapters, and independent config tests."""

from __future__ import annotations

import base64
import io
import json
import struct
import sys
import types
import wave
from pathlib import Path
from types import SimpleNamespace

import httpx
import pytest

from app.core.config import Settings
from app.core.exceptions import ProblemException
from app.providers.factory import ProviderRegistry
from app.providers.llm.cloud_adapters import GeminiLLMProvider, OpenAILLMProvider
from app.providers.mock.providers import MockLLMProvider, MockSTTProvider, MockTTSProvider
from app.providers.stt.local_whisper import FasterWhisperSTTProvider
from app.providers.tts.google_cloud_tts import GoogleCloudTTSProvider
from app.providers.tts.piper_tts import PiperVietnameseTTSProvider, resample_pcm16_mono


def _wav_bytes(rate: int = 22050, duration_ms: int = 200) -> bytes:
    buf = io.BytesIO()
    n = int(rate * duration_ms / 1000)
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(rate)
        wf.writeframes(struct.pack("<" + "h" * n, *[1000 if i % 2 == 0 else -1000 for i in range(n)]))
    return buf.getvalue()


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


def test_independent_provider_selection_and_no_silent_mock_fallback(tmp_path: Path) -> None:
    s1 = Settings(llm_provider="gemini", gemini_api_key="", stt_provider="mock", tts_provider="mock")
    reg1 = ProviderRegistry(s1)
    with pytest.raises(ProblemException) as exc1:
        reg1.get_llm()
    assert exc1.value.status_code == 503
    assert exc1.value.error_code == "AI_PROVIDER_UNCONFIGURED"
    assert reg1.get_stt().transcribe is not None

    s2 = Settings(
        llm_provider="mock",
        stt_provider="faster-whisper",
        tts_provider="piper",
        local_model_cache_dir=str(tmp_path),
    )
    reg2 = ProviderRegistry(s2)
    assert isinstance(reg2.get_stt(), FasterWhisperSTTProvider)
    assert isinstance(reg2.get_tts(), PiperVietnameseTTSProvider)

    with pytest.raises(ProblemException) as exc2:
        Settings(tts_provider="google-cloud-tts", google_cloud_tts_api_key="").readiness_report()
        ProviderRegistry(Settings(tts_provider="google-cloud-tts", google_cloud_tts_api_key="")).get_tts()
    assert exc2.value.error_code == "AI_PROVIDER_UNCONFIGURED"


@pytest.mark.asyncio
async def test_gemini_native_tool_calling_and_error_mapping() -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        body = json.loads(request.content.decode("utf-8"))
        assert "tools" in body and "functionDeclarations" in body["tools"][0]
        assert request.headers["x-goog-api-key"] == "fake-key"
        return httpx.Response(
            200,
            json={
                "candidates": [
                    {
                        "content": {
                            "parts": [
                                {"functionCall": {"name": "iot.set_power", "args": {"deviceId": "11111111-1111-4111-8111-111111111111", "power": True}}},
                                {"text": "Đang bật đèn học."},
                            ]
                        }
                    }
                ],
                "usageMetadata": {"promptTokenCount": 42, "candidatesTokenCount": 11, "totalTokenCount": 53},
            },
        )

    provider = GeminiLLMProvider(
        api_key="fake-key",
        model="gemini-2.5-flash",
        transport=httpx.MockTransport(handler),
    )
    res = await provider.generate_turn(
        system_prompt="sys",
        user_text="Bật đèn học",
        history=[],
        allowed_devices=[{"deviceId": "11111111-1111-4111-8111-111111111111", "name": "Đèn học"}],
        allowed_robots=[],
        allowed_tools=[{"name": "iot.set_power", "description": "Toggle", "parameters": {"type": "object", "properties": {"power": {"type": "boolean"}}}}],
    )
    assert res.simulated is False
    assert res.provider == "gemini:gemini-2.5-flash"
    assert res.proposed_tools[0]["toolName"] == "iot.set_power"
    assert res.usage["totalTokens"] == 53

    for http_code, expected_err in [(401, "AI_PROVIDER_AUTH_FAILED"), (404, "AI_PROVIDER_INVALID_MODEL"), (429, "AI_PROVIDER_RATE_LIMITED"), (503, "AI_PROVIDER_UNAVAILABLE")]:
        err_provider = GeminiLLMProvider(
            api_key="fake-key",
            model="gemini-2.5-flash",
            transport=httpx.MockTransport(lambda req, c=http_code: httpx.Response(c, json={"error": "boom"})),
        )
        with pytest.raises(ProblemException) as exc:
            await err_provider.generate_turn(system_prompt="s", user_text="hi", history=[], allowed_devices=[], allowed_robots=[], allowed_tools=[])
        assert exc.value.error_code == expected_err


@pytest.mark.asyncio
async def test_openai_native_tool_calling_and_timeout() -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(
            200,
            json={
                "choices": [
                    {
                        "message": {
                            "content": None,
                            "tool_calls": [
                                {
                                    "id": "call_1",
                                    "type": "function",
                                    "function": {"name": "robot.set_volume", "arguments": '{"robotId":"aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa","volume":60}'},
                                }
                            ],
                        }
                    }
                ],
                "usage": {"prompt_tokens": 20, "completion_tokens": 9, "total_tokens": 29},
            },
        )

    provider = OpenAILLMProvider("sk-fake", "gpt-4o-mini", transport=httpx.MockTransport(handler))
    res = await provider.generate_turn(
        system_prompt="s",
        user_text="Chỉnh âm lượng 60",
        history=[],
        allowed_devices=[],
        allowed_robots=[{"robotId": "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"}],
        allowed_tools=[{"name": "robot.set_volume", "description": "Set volume", "parameters": {"type": "object", "properties": {}}}],
    )
    assert res.simulated is False
    assert res.proposed_tools[0]["arguments"]["volume"] == 60
    assert res.usage["totalTokens"] == 29

    def timeout_handler(req: httpx.Request) -> httpx.Response:
        raise httpx.ReadTimeout("timeout", request=req)

    t_provider = OpenAILLMProvider("sk-fake", "gpt-4o-mini", transport=httpx.MockTransport(timeout_handler))
    with pytest.raises(ProblemException) as exc:
        await t_provider.generate_turn(system_prompt="s", user_text="hi", history=[], allowed_devices=[], allowed_robots=[], allowed_tools=[])
    assert exc.value.status_code == 504


@pytest.mark.asyncio
async def test_faster_whisper_silence_missing_model_and_mocked_transcription(tmp_path: Path, monkeypatch) -> None:
    stt = FasterWhisperSTTProvider(model_size="tiny", cache_dir=str(tmp_path), allow_download=False)
    # Silence short-circuits cleanly without needing model weights
    silent_res = await stt.transcribe(pcm_s16le_16khz=b"\x00\x00" * 3200, language_hint="vi")
    assert silent_res.text == ""
    assert silent_res.simulated is False

    # Missing model raises 503 LOCAL_STT_MODEL_MISSING instead of silent mock fallback
    loud_pcm = struct.pack("<" + "h" * 1600, *([5000, -5000] * 800))
    with pytest.raises(ProblemException) as exc:
        await stt.transcribe(pcm_s16le_16khz=loud_pcm, language_hint="vi")
    assert exc.value.status_code == 503
    assert exc.value.error_code == "LOCAL_STT_MODEL_MISSING"

    # Mock faster_whisper module with fake WhisperModel to test transcription pipeline
    class FakeWhisperModel:
        def __init__(self, *args, **kwargs):
            pass

        def transcribe(self, audio, language="vi", vad_filter=False, beam_size=1):
            return [SimpleNamespace(text="Bật đèn học")], SimpleNamespace(language=language)

    fake_mod = types.ModuleType("faster_whisper")
    fake_mod.WhisperModel = FakeWhisperModel  # type: ignore[attr-defined]
    monkeypatch.setitem(sys.modules, "faster_whisper", fake_mod)
    stt2 = FasterWhisperSTTProvider(model_size="tiny", cache_dir=str(tmp_path), allow_download=False)
    ok_res = await stt2.transcribe(pcm_s16le_16khz=loud_pcm, language_hint="vi")
    assert ok_res.text == "Bật đèn học"
    assert ok_res.simulated is False
    assert ok_res.provider == "faster-whisper:tiny-int8"


@pytest.mark.asyncio
async def test_piper_tts_resampling_missing_model_and_google_cloud_tts(tmp_path: Path, monkeypatch) -> None:
    missing_onnx = tmp_path / "vi_VN-vais1000-medium.onnx"
    piper_provider = PiperVietnameseTTSProvider(model_path=missing_onnx)
    with pytest.raises(ProblemException) as exc:
        await piper_provider.synthesize(text="Xin chào", language="vi")
    assert exc.value.status_code == 503
    assert exc.value.error_code == "LOCAL_TTS_MODEL_MISSING"

    # Verify pure NumPy resampling 22050Hz -> 16000Hz works cleanly
    src_pcm = _wav_bytes(22050, 100)[44:]
    dst_pcm = resample_pcm16_mono(src_pcm, 22050, 16000)
    assert abs(len(dst_pcm) // 2 - 1600) <= 5

    # Mock PiperVoice.load when model files exist
    missing_onnx.write_bytes(b"onnx")
    Path(f"{missing_onnx}.json").write_text("{}", encoding="utf-8")

    class FakeVoice:
        def synthesize_wav(self, text: str, wav_file: wave.Wave_write, set_wav_format: bool = True) -> None:
            wav_file.setnchannels(1)
            wav_file.setsampwidth(2)
            wav_file.setframerate(22050)
            wav_file.writeframes(struct.pack("<" + "h" * 2205, *([500] * 2205)))

    class FakePiperVoiceCls:
        @staticmethod
        def load(path: str):
            return FakeVoice()

    fake_piper = types.ModuleType("piper")
    fake_piper.PiperVoice = FakePiperVoiceCls  # type: ignore[attr-defined]
    monkeypatch.setitem(sys.modules, "piper", fake_piper)

    tts_res = await PiperVietnameseTTSProvider(model_path=missing_onnx).synthesize(text="Xin chào", language="vi", target_sample_rate_hz=16000)
    assert tts_res.simulated is False
    assert tts_res.sample_rate_hz == 16000
    assert tts_res.provider == "piper:vi_VN-vais1000-medium"
    with wave.open(io.BytesIO(tts_res.audio_bytes), "rb") as wf:
        assert wf.getframerate() == 16000 and wf.getnchannels() == 1

    # Google Cloud TTS mocked response
    sample_wav_b64 = base64.b64encode(_wav_bytes(16000, 150)).decode("ascii")
    g_provider = GoogleCloudTTSProvider(
        api_key="fake-gcp-key",
        transport=httpx.MockTransport(lambda req: httpx.Response(200, json={"audioContent": sample_wav_b64})),
    )
    g_res = await g_provider.synthesize(text="Chào Minh", language="vi", target_sample_rate_hz=16000)
    assert g_res.simulated is False
    assert g_res.provider.startswith("google-cloud-tts:")
    assert g_res.sample_rate_hz == 16000


@pytest.mark.asyncio
async def test_mock_llm_phase7_tool_proposals_and_gemini_schema_sanitization() -> None:
    from app.providers.llm.cloud_adapters import _sanitize_gemini_schema
    from app.tools.registry import get_allowed_tool_descriptions, validate_tool_call

    llm = MockLLMProvider()

    start_res = await llm.generate_turn(
        system_prompt="sys",
        user_text="Bắt đầu pomodoro 30 phút giúp mình",
        history=[],
        allowed_devices=[],
        allowed_robots=[],
        allowed_tools=[],
    )
    assert start_res.proposed_tools[0]["toolName"] == "learning.start_pomodoro"
    assert start_res.proposed_tools[0]["arguments"]["focusMinutes"] == 30
    assert validate_tool_call("learning.start_pomodoro", start_res.proposed_tools[0]["arguments"]) is not None

    stop_res = await llm.generate_turn(
        system_prompt="sys",
        user_text="Dừng pomodoro ngay",
        history=[],
        allowed_devices=[],
        allowed_robots=[],
        allowed_tools=[],
    )
    assert stop_res.proposed_tools[0]["toolName"] == "learning.stop_pomodoro"
    assert validate_tool_call("learning.stop_pomodoro", stop_res.proposed_tools[0]["arguments"]) is not None

    rem_res = await llm.generate_turn(
        system_prompt="sys",
        user_text="Nhắc tôi nộp bài tập lúc 8 giờ",
        history=[],
        allowed_devices=[],
        allowed_robots=[],
        allowed_tools=[],
    )
    assert rem_res.proposed_tools[0]["toolName"] == "reminder.create"
    assert validate_tool_call("reminder.create", rem_res.proposed_tools[0]["arguments"]) is not None

    scene_id = "11111111-1111-4111-8111-111111111111"
    scene_res = await llm.generate_turn(
        system_prompt="sys",
        user_text=f"Kích hoạt scene {scene_id}",
        history=[],
        allowed_devices=[],
        allowed_robots=[],
        allowed_tools=[],
    )
    assert scene_res.proposed_tools[0]["toolName"] == "scene.execute"
    assert scene_res.proposed_tools[0]["arguments"]["sceneId"] == scene_id

    for tool in get_allowed_tool_descriptions():
        sanitized = _sanitize_gemini_schema(tool["parameters"])
        assert "anyOf" not in json.dumps(sanitized)
        assert sanitized.get("type") == "object"
