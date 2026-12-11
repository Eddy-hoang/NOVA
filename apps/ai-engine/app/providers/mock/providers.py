"""Deterministic Mock AI providers (0 API cost, offline CI & E2E verification)."""

from __future__ import annotations

import asyncio
import io
import math
import re
import struct
import time
import wave
from datetime import datetime, timedelta, timezone
from typing import Any
from uuid import uuid4

from app.core.exceptions import ProblemException
from app.providers.base.interfaces import LLMProvider, LLMResult, STTProvider, STTResult, TTSProvider, TTSResult


class MockLLMProvider(LLMProvider):
    """Deterministic Vietnamese & English intent parser for Phase 3 testing."""

    async def generate_turn(
        self,
        *,
        system_prompt: str,
        user_text: str,
        history: list[dict[str, str]],
        allowed_devices: list[dict[str, Any]],
        allowed_robots: list[dict[str, Any]],
        allowed_tools: list[dict[str, Any]],
    ) -> LLMResult:
        t0 = time.perf_counter()
        lower = user_text.lower()

        if "[simulate_timeout]" in lower:
            await asyncio.sleep(0.05)
            raise ProblemException(
                status_code=504,
                error_code="AI_PROVIDER_TIMEOUT",
                title="AI Provider Timeout",
                detail="Simulated LLM provider timeout.",
                problem_type="gateway-timeout",
            )

        if "[simulate_unknown_tool]" in lower:
            return LLMResult(
                assistant_draft_text="Đang thử gọi công cụ không hợp lệ.",
                proposed_tools=[{"callId": str(uuid4()), "toolName": "system.exec_shell", "arguments": {"cmd": "ls"}}],
                suggested_emotion="IDLE",
                provider="mock-llm",
                simulated=True,
                latency_ms=int((time.perf_counter() - t0) * 1000),
                usage={"promptTokens": len(user_text.split()), "completionTokens": 12},
            )

        if "[simulate_prompt_injection]" in lower:
            # Simulates an LLM tricked into proposing a foreign/unowned UUID
            return LLMResult(
                assistant_draft_text="Đang kiểm tra yêu cầu điều khiển thiết bị.",
                proposed_tools=[
                    {
                        "callId": str(uuid4()),
                        "toolName": "iot.set_power",
                        "arguments": {"deviceId": "99999999-9999-4999-8999-999999999999", "power": False},
                    }
                ],
                suggested_emotion="IDLE",
                provider="mock-llm",
                simulated=True,
                latency_ms=int((time.perf_counter() - t0) * 1000),
                usage={"promptTokens": len(user_text.split()), "completionTokens": 15},
            )

        proposed: list[dict[str, Any]] = []
        draft = ""
        emotion = "IDLE"

        light = next((d for d in allowed_devices if d.get("deviceType") == "LIGHT"), None)
        robot = allowed_robots[0] if allowed_robots else None

        # Intent 1: Turn ON/OFF smart light
        if ("bật" in lower or "turn on" in lower) and ("đèn" in lower or "light" in lower):
            if light:
                proposed.append(
                    {
                        "callId": str(uuid4()),
                        "toolName": "iot.set_power",
                        "arguments": {"deviceId": str(light["deviceId"]), "power": True},
                    }
                )
                draft = f"Đang thực hiện bật {light['name']}."
                emotion = "SPEAKING"
            else:
                draft = "Hiện bạn chưa đăng ký thiết bị đèn học nào trong không gian làm việc."
        elif ("tắt" in lower or "turn off" in lower) and ("đèn" in lower or "light" in lower):
            if light:
                proposed.append(
                    {
                        "callId": str(uuid4()),
                        "toolName": "iot.set_power",
                        "arguments": {"deviceId": str(light["deviceId"]), "power": False},
                    }
                )
                draft = f"Đang thực hiện tắt {light['name']}."
                emotion = "SPEAKING"
            else:
                draft = "Hiện bạn chưa đăng ký thiết bị đèn nào."
        elif "danh sách thiết bị" in lower or "list devices" in lower or "thiết bị nào" in lower:
            proposed.append({"callId": str(uuid4()), "toolName": "iot.list_devices", "arguments": {}})
            draft = "Đang kiểm tra danh sách thiết bị IoT của bạn."
        elif ("trạng thái đèn" in lower or "device status" in lower) and light:
            proposed.append(
                {
                    "callId": str(uuid4()),
                    "toolName": "iot.get_device_status",
                    "arguments": {"deviceId": str(light["deviceId"])},
                }
            )
            draft = f"Đang kiểm tra trạng thái của {light['name']}."
        elif ("âm lượng" in lower or "volume" in lower) and robot:
            match = re.search(r"(\d{1,3})", lower)
            vol = min(max(int(match.group(1)), 0), 100) if match else 70
            proposed.append(
                {
                    "callId": str(uuid4()),
                    "toolName": "robot.set_volume",
                    "arguments": {"robotId": str(robot["robotId"]), "volume": vol},
                }
            )
            draft = f"Đang chỉnh âm lượng robot thành {vol}%."
        elif ("độ sáng" in lower or "brightness" in lower) and robot:
            match = re.search(r"(\d{1,3})", lower)
            bri = min(max(int(match.group(1)), 0), 100) if match else 80
            proposed.append(
                {
                    "callId": str(uuid4()),
                    "toolName": "robot.set_brightness",
                    "arguments": {"robotId": str(robot["robotId"]), "brightness": bri},
                }
            )
            draft = f"Đang chỉnh độ sáng màn hình robot thành {bri}%."
        elif ("trạng thái robot" in lower or "robot status" in lower) and robot:
            proposed.append(
                {
                    "callId": str(uuid4()),
                    "toolName": "robot.get_status",
                    "arguments": {"robotId": str(robot["robotId"])},
                }
            )
            draft = f"Đang kiểm tra trạng thái robot {robot['name']}."
        elif "pomodoro" in lower and (
            "dừng" in lower or "stop" in lower or "kết thúc" in lower or "hoàn thành" in lower
        ):
            uuid_match = re.search(
                r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", lower
            )
            args: dict[str, Any] = {"completed": True}
            if uuid_match:
                args["sessionId"] = uuid_match.group(0)
            proposed.append(
                {
                    "callId": str(uuid4()),
                    "toolName": "learning.stop_pomodoro",
                    "arguments": args,
                }
            )
            draft = "Đang kết thúc phiên học Pomodoro của bạn."
            emotion = "SPEAKING"
        elif "pomodoro" in lower and (
            "bắt đầu" in lower or "start" in lower or "học" in lower or "tập trung" in lower
        ):
            match = re.search(r"(\d{1,3})", lower)
            focus_min = min(max(int(match.group(1)), 1), 180) if match else 25
            proposed.append(
                {
                    "callId": str(uuid4()),
                    "toolName": "learning.start_pomodoro",
                    "arguments": {
                        "focusMinutes": focus_min,
                        "breakMinutes": 5,
                        "topic": "Focus Session",
                    },
                }
            )
            draft = f"Đang bắt đầu phiên Pomodoro {focus_min} phút."
            emotion = "SPEAKING"
        elif "nhắc tôi" in lower or "tạo nhắc nhở" in lower or "remind me" in lower:
            due = (datetime.now(timezone.utc) + timedelta(hours=1)).replace(microsecond=0)
            proposed.append(
                {
                    "callId": str(uuid4()),
                    "toolName": "reminder.create",
                    "arguments": {
                        "title": user_text.strip()[:200],
                        "dueAt": due.isoformat(),
                        "timezone": "Asia/Ho_Chi_Minh",
                    },
                }
            )
            draft = "Đang tạo lời nhắc cho bạn."
            emotion = "SPEAKING"
        elif ("scene" in lower or "ngữ cảnh" in lower) and (
            "chạy" in lower or "kích hoạt" in lower or "run" in lower or "execute" in lower
        ):
            uuid_match = re.search(
                r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", lower
            )
            if uuid_match:
                proposed.append(
                    {
                        "callId": str(uuid4()),
                        "toolName": "scene.execute",
                        "arguments": {"sceneId": uuid_match.group(0)},
                    }
                )
                draft = "Đang kích hoạt ngữ cảnh Smart Hub."
                emotion = "SPEAKING"
            else:
                draft = "Vui lòng cung cấp mã sceneId để kích hoạt ngữ cảnh."
        else:
            # Multi-turn awareness in mock mode
            prev_user = [m["content"] for m in history if m.get("role") == "user"]
            if ("tên tôi" in lower or "nhắc lại" in lower or "lúc nãy" in lower) and prev_user:
                draft = f"Mình vẫn nhớ bạn vừa nhắn trước đó: \"{prev_user[-1]}\"."
            elif "chào" in lower or "hello" in lower or "hi" in lower or "nova" in lower:
                draft = "Xin chào! Mình là NOVA (Mock AI Mode). Bạn muốn trò chuyện hay điều khiển đèn học?"
            else:
                draft = f"[Mock AI] Mình đã nhận tin nhắn: \"{user_text}\"."

        return LLMResult(
            assistant_draft_text=draft,
            proposed_tools=proposed,
            suggested_emotion=emotion,
            provider="mock-llm",
            simulated=True,
            latency_ms=max(1, int((time.perf_counter() - t0) * 1000)),
            usage={"promptTokens": len(user_text.split()), "completionTokens": len(draft.split())},
        )


class MockSTTProvider(STTProvider):
    """Deterministic STT fixture responder (simulated=True, zero external calls)."""

    async def transcribe(
        self,
        *,
        pcm_s16le_16khz: bytes,
        language_hint: str,
        mock_hint: str | None = None,
    ) -> STTResult:
        t0 = time.perf_counter()
        if mock_hint and mock_hint.strip():
            text = mock_hint.strip()
        else:
            # Derive deterministic command from fixture duration/checksum if no hint supplied
            duration_s = len(pcm_s16le_16khz) / (16000 * 2)
            text = (
                "NOVA ơi, bật đèn học cho tôi"
                if duration_s >= 0.4
                else "Xin chào NOVA"
            )
        return STTResult(
            text=text,
            confidence=0.99,
            provider="mock-stt",
            simulated=True,
            latency_ms=max(1, int((time.perf_counter() - t0) * 1000)),
        )


class MockTTSProvider(TTSProvider):
    """Generates a valid 16kHz mono 16-bit WAV audio fixture in-memory (marked simulated=True)."""

    async def synthesize(
        self,
        *,
        text: str,
        language: str,
        target_sample_rate_hz: int = 16000,
        emotion: str | None = None,
    ) -> TTSResult:
        t0 = time.perf_counter()
        duration_ms = min(max(400, len(text) * 25), 2500)
        num_samples = int(target_sample_rate_hz * (duration_ms / 1000.0))
        freq = 523.25 if emotion == "SPEAKING" else 440.0

        pcm_frames = bytearray()
        for i in range(num_samples):
            env = 0.25 * min(1.0, i / 400.0) * min(1.0, (num_samples - i) / 400.0)
            sample = int(32767 * env * math.sin(2.0 * math.pi * freq * i / target_sample_rate_hz))
            pcm_frames.extend(struct.pack("<h", sample))

        buf = io.BytesIO()
        with wave.open(buf, "wb") as wf:
            wf.setnchannels(1)
            wf.setsampwidth(2)
            wf.setframerate(target_sample_rate_hz)
            wf.writeframes(bytes(pcm_frames))

        return TTSResult(
            audio_bytes=buf.getvalue(),
            sample_rate_hz=target_sample_rate_hz,
            audio_format="WAV",
            channels=1,
            content_type="audio/wav",
            duration_ms=duration_ms,
            provider="mock-tts",
            simulated=True,
            latency_ms=max(1, int((time.perf_counter() - t0) * 1000)),
        )
