"""FastAPI internal endpoint integration tests (Auth, RFC 9457, Orchestrator, Speech)."""

from __future__ import annotations

import base64
import io
import time
import wave
from uuid import uuid4

import jwt
from fastapi.testclient import TestClient

from app.core.config import get_settings
from app.main import create_app


def _make_internal_token(secret: str = "CHANGE_ME_INTERNAL_SERVICE_SECRET", expired: bool = False) -> str:
    now = int(time.time())
    payload = {
        "iss": "nova-aiot-backend",
        "sub": "nova-backend",
        "iat": now,
        "exp": now - 60 if expired else now + 120,
    }
    return jwt.encode(payload, secret.encode("utf-8"), algorithm="HS256")


def _sample_wav_b64() -> str:
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(16000)
        wf.writeframes(b"\x01\x00" * 8000)
    return base64.b64encode(buf.getvalue()).decode("ascii")


def test_health_auth_enforcement_and_orchestrator_flow(monkeypatch) -> None:
    monkeypatch.setenv("INTERNAL_SERVICE_JWT_SECRET", "CHANGE_ME_INTERNAL_SERVICE_SECRET")
    monkeypatch.setenv("AI_PROVIDER_MODE", "mock")
    get_settings.cache_clear()
    app = create_app()
    client = TestClient(app)

    # 1. Health endpoint open
    h = client.get("/internal/v1/health")
    assert h.status_code == 200
    assert h.json()["providerMode"] == "mock"

    # 2. Missing/invalid internal auth -> RFC 9457 401
    unauth = client.post(
        "/internal/v1/orchestrator/turn",
        json={
            "tenantId": str(uuid4()),
            "userId": str(uuid4()),
            "conversationId": str(uuid4()),
            "userText": "hi",
            "recentHistory": [],
            "allowedDevices": [],
        },
    )
    assert unauth.status_code == 401
    assert unauth.headers["content-type"].startswith("application/problem+json")
    assert unauth.json()["errorCode"] == "INTERNAL_AUTH_MISSING"

    expired = client.post(
        "/internal/v1/orchestrator/turn",
        headers={"X-Internal-Auth": f"Bearer {_make_internal_token(expired=True)}"},
        json={
            "tenantId": str(uuid4()),
            "userId": str(uuid4()),
            "conversationId": str(uuid4()),
            "userText": "hi",
            "recentHistory": [],
            "allowedDevices": [],
        },
    )
    assert expired.status_code == 401
    assert expired.json()["errorCode"] == "INTERNAL_AUTH_INVALID"

    # 3. Unknown tool simulation is safely stripped at orchestrator layer
    auth_headers = {"X-Internal-Auth": f"Bearer {_make_internal_token()}", "X-Request-Id": str(uuid4())}
    unk = client.post(
        "/internal/v1/orchestrator/turn",
        headers=auth_headers,
        json={
            "tenantId": str(uuid4()),
            "userId": str(uuid4()),
            "conversationId": str(uuid4()),
            "userText": "[SIMULATE_UNKNOWN_TOOL] run shell",
            "recentHistory": [],
            "allowedDevices": [],
        },
    )
    assert unk.status_code == 200
    assert unk.json()["proposedTools"] == []

    # 4. Honest tool response synthesis reflects real DENIED / ACKNOWLEDGED
    resp_ack = client.post(
        "/internal/v1/orchestrator/respond",
        headers=auth_headers,
        json={
            "tenantId": str(uuid4()),
            "userId": str(uuid4()),
            "conversationId": str(uuid4()),
            "userText": "bật đèn",
            "assistantDraftText": "Đang bật",
            "toolResults": [
                {"callId": "1", "toolName": "iot.set_power", "outcome": "ACKNOWLEDGED", "data": {"power": "ON", "deviceName": "Study Light"}}
            ],
        },
    )
    assert resp_ack.status_code == 200
    assert "ACK" in resp_ack.json()["finalText"]

    resp_timeout = client.post(
        "/internal/v1/orchestrator/respond",
        headers=auth_headers,
        json={
            "tenantId": str(uuid4()),
            "userId": str(uuid4()),
            "conversationId": str(uuid4()),
            "userText": "bật đèn",
            "assistantDraftText": "Đang bật",
            "toolResults": [{"callId": "1", "toolName": "iot.set_power", "outcome": "TIMEOUT"}],
        },
    )
    assert resp_timeout.status_code == 200
    assert "quá hạn" in resp_timeout.json()["finalText"]

    # 5. Speech STT + TTS roundtrip
    stt = client.post(
        "/internal/v1/speech/stt",
        headers=auth_headers,
        json={"sessionId": str(uuid4()), "audioBase64": _sample_wav_b64(), "sampleRateHz": 16000, "format": "WAV", "languageHint": "vi"},
    )
    assert stt.status_code == 200
    assert stt.json()["simulated"] is True

    tts = client.post(
        "/internal/v1/speech/tts",
        headers=auth_headers,
        json={"text": "Đã bật đèn học.", "language": "vi", "targetSampleRateHz": 16000, "emotion": "SPEAKING"},
    )
    assert tts.status_code == 200
    assert tts.json()["simulated"] is True
    assert len(base64.b64decode(tts.json()["audioBase64"])) > 44
