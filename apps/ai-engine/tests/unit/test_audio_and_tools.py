"""Audio validation, tool registry, and orchestrator unit tests."""

from __future__ import annotations

import base64
import io
import wave

import pytest

from app.core.exceptions import ProblemException
from app.speech.audio_processor import decode_and_validate_audio
from app.tools.registry import validate_tool_call


def _make_wav_b64(duration_ms: int = 500, sample_rate: int = 16000, channels: int = 1) -> str:
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(channels)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(b"\x00\x01" * int(sample_rate * duration_ms / 1000))
    return base64.b64encode(buf.getvalue()).decode("ascii")


def test_audio_validation_accepts_valid_wav_and_pcm() -> None:
    wav_res = decode_and_validate_audio(audio_base64=_make_wav_b64(400), audio_format="WAV")
    assert wav_res.sample_rate_hz == 16000
    assert wav_res.channels == 1
    assert wav_res.duration_ms == 400

    pcm_b64 = base64.b64encode(b"\x01\x00" * 1600).decode("ascii")
    pcm_res = decode_and_validate_audio(audio_base64=pcm_b64, audio_format="PCM_S16LE")
    assert pcm_res.duration_ms == 100


def test_audio_validation_rejects_corrupt_oversize_and_wrong_rate() -> None:
    with pytest.raises(ProblemException) as exc1:
        decode_and_validate_audio(audio_base64="not-valid-base64!!!", audio_format="WAV")
    assert exc1.value.error_code == "AUDIO_INVALID_BASE64"

    with pytest.raises(ProblemException) as exc2:
        decode_and_validate_audio(
            audio_base64=base64.b64encode(b"RIFFbad").decode("ascii"), audio_format="WAV"
        )
    assert exc2.value.error_code == "AUDIO_CORRUPT_WAV"

    with pytest.raises(ProblemException) as exc3:
        decode_and_validate_audio(audio_base64=_make_wav_b64(sample_rate=48000), audio_format="WAV")
    assert exc3.value.error_code == "AUDIO_UNSUPPORTED_FORMAT"

    with pytest.raises(ProblemException) as exc4:
        decode_and_validate_audio(audio_base64=_make_wav_b64(duration_ms=500), audio_format="WAV", max_bytes=100)
    assert exc4.value.error_code == "AUDIO_BUFFER_OVERFLOW"


def test_tool_registry_validates_known_and_rejects_unknown_or_out_of_range() -> None:
    ok = validate_tool_call("robot.set_volume", {"robotId": "11111111-1111-4111-8111-111111111111", "volume": 75})
    assert ok == {"robotId": "11111111-1111-4111-8111-111111111111", "volume": 75}

    assert validate_tool_call("system.exec", {"cmd": "whoami"}) is None
    assert validate_tool_call("learning.start_pomodoro", {"workMinutes": 25}) is None
    assert validate_tool_call("robot.set_volume", {"robotId": "11111111-1111-4111-8111-111111111111", "volume": 150}) is None


def test_phase7_tool_schemas_validate_and_reject_invalid_args() -> None:
    scene_ok = validate_tool_call(
        "scene.execute", {"sceneId": "11111111-1111-4111-8111-111111111111"}
    )
    assert scene_ok == {"sceneId": "11111111-1111-4111-8111-111111111111"}
    assert validate_tool_call("scene.execute", {"sceneId": "not-a-uuid"}) is None

    rem_ok = validate_tool_call(
        "reminder.create",
        {
            "title": "Ôn tập chương 5",
            "dueAt": "2026-12-15T14:00:00Z",
            "timezone": "Asia/Ho_Chi_Minh",
        },
    )
    assert rem_ok is not None
    assert rem_ok["title"] == "Ôn tập chương 5"
    assert validate_tool_call("reminder.create", {"title": "", "dueAt": "2026-12-15T14:00:00Z"}) is None

    pomo_start = validate_tool_call(
        "learning.start_pomodoro", {"focusMinutes": 25, "breakMinutes": 5, "topic": "Math"}
    )
    assert pomo_start == {"focusMinutes": 25, "breakMinutes": 5, "topic": "Math"}
    assert validate_tool_call("learning.start_pomodoro", {"focusMinutes": 0}) is None

    pomo_stop = validate_tool_call("learning.stop_pomodoro", {"completed": True})
    assert pomo_stop == {"sessionId": None, "completed": True}
    assert validate_tool_call("learning.stop_pomodoro", {"unknownField": 1}) is None
