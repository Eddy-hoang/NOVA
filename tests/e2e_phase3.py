"""
End-to-End 27-Step Acceptance Scenario & Benchmark for NOVA AIoT Phase 3.
Exercises live PostgreSQL, live Mosquitto, live Spring Boot Backend (port 8080),
live Python AI Engine (port 8000, Mock Mode), live Robot Simulator (WS),
and live IoT Simulator (MQTT).
"""

from __future__ import annotations

import argparse
import asyncio
import base64
import hashlib
import hmac
import io
import json
import math
import secrets
import statistics
import struct
import subprocess
import sys
import time
import wave
from pathlib import Path
from uuid import uuid4

import httpx
import websockets

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools/robot-simulator"))
sys.path.insert(0, str(ROOT / "tools/iot-simulator"))

from iot_sim.devices import DeviceKind, SimulatedIotDevice  # noqa: E402
from iot_sim.mqtt_client import create_mqtt_client  # noqa: E402
from robot_sim.state import SimulatedRobot  # noqa: E402

API_BASE = "http://127.0.0.1:8080/api/v1"
AI_BASE = "http://127.0.0.1:8000/internal/v1"
WS_ROBOT_URL = "ws://127.0.0.1:8080/ws/robot"


def load_env() -> dict[str, str]:
    env: dict[str, str] = {}
    for line in (ROOT / ".env").read_text(encoding="utf-8").splitlines():
        if "=" in line and not line.startswith("#"):
            k, v = line.split("=", 1)
            env[k.strip()] = v.strip()
    return env


def decode_internal_secret(secret: str) -> bytes:
    try:
        decoded = base64.b64decode(secret, validate=True)
        if len(decoded) >= 16:
            return decoded
    except Exception:
        pass
    return secret.encode("utf-8")


def mint_internal_jwt(secret: str, issuer: str = "nova-aiot-backend") -> str:
    def b64u(data: bytes) -> str:
        return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")

    now = int(time.time())
    header = b64u(json.dumps({"alg": "HS256", "typ": "JWT"}, separators=(",", ":")).encode("utf-8"))
    payload = b64u(
        json.dumps(
            {"iss": issuer, "sub": "e2e-verifier", "iat": now, "exp": now + 120},
            separators=(",", ":"),
        ).encode("utf-8")
    )
    signing_input = f"{header}.{payload}".encode("ascii")
    sig = hmac.new(decode_internal_secret(secret), signing_input, hashlib.sha256).digest()
    return f"{header}.{payload}.{b64u(sig)}"


def make_test_wav_base64(duration_sec: float = 0.35, freq_hz: float = 440.0) -> str:
    sample_rate = 16000
    n_frames = int(sample_rate * duration_sec)
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        frames = b"".join(
            struct.pack("<h", int(8000 * math.sin(2 * math.pi * freq_hz * i / sample_rate)))
            for i in range(n_frames)
        )
        wf.writeframes(frames)
    return base64.b64encode(buf.getvalue()).decode("ascii")


def percentile(values: list[float], pct: float) -> float:
    ordered = sorted(values)
    idx = min(len(ordered) - 1, max(0, int(math.ceil((pct / 100.0) * len(ordered))) - 1))
    return ordered[idx]


def check_containers_healthy() -> None:
    res = subprocess.run(
        ["docker", "ps", "--filter", "name=nova-", "--format", "{{.Names}}={{.Status}}"],
        capture_output=True,
        text=True,
        check=True,
    )
    out = res.stdout.strip()
    assert "nova-postgres" in out and "(healthy)" in out, f"nova-postgres not healthy: {out}"
    assert "nova-mosquitto" in out and "(healthy)" in out, f"nova-mosquitto not healthy: {out}"
    print("[Step 1] Docker containers healthy:", out.replace("\n", " | "))


async def run_offline_resilience_check() -> None:
    async with httpx.AsyncClient(base_url=API_BASE, timeout=15.0) as client:
        suffix = secrets.token_hex(4)
        reg = await client.post(
            "/auth/register",
            json={"email": f"off-{suffix}@nova.local", "password": "OfflinePass123!", "displayName": "Offline"},
        )
        assert reg.status_code == 201, reg.text
        headers = {"Authorization": f"Bearer {reg.json()['accessToken']}"}

        conv = await client.post("/conversations", headers=headers, json={"title": "Offline Check"})
        assert conv.status_code == 201, conv.text
        cid = conv.json()["id"]

        chat_fail = await client.post(f"/conversations/{cid}/messages", headers=headers, json={"content": "Xin chào"})
        assert chat_fail.status_code == 503, f"Expected 503 when AI Engine offline, got {chat_fail.status_code}: {chat_fail.text}"
        assert chat_fail.json().get("errorCode") == "AI_ENGINE_UNAVAILABLE", chat_fail.text

        devs = await client.get("/devices", headers=headers)
        assert devs.status_code == 200, devs.text
        print("[Step 27] AI Engine offline resilience passed: chat returned 503 while /api/v1/devices stayed 200")


async def run_e2e() -> None:
    env = load_env()
    check_containers_healthy()

    acl_path = ROOT / "infrastructure/mosquitto/config/acl.conf"
    passwd_path = ROOT / "infrastructure/mosquitto/config/passwd"
    acl_backup = acl_path.read_text(encoding="utf-8")
    passwd_backup = passwd_path.read_bytes()

    try:
        async with httpx.AsyncClient(base_url=API_BASE, timeout=20.0) as client, httpx.AsyncClient(
            base_url=AI_BASE, timeout=10.0
        ) as ai_client:
            # Step 2: Java Backend health
            jh = await client.get("/health")
            assert jh.status_code == 200 and jh.json()["status"] == "UP", jh.text
            print("[Step 2] Java Backend /api/v1/health UP")

            # Step 3-4: Python AI Engine health (200) & unauthenticated protected route rejected (401)
            unauth_ai = await ai_client.post("/speech/tts", json={"text": "test", "language": "vi"})
            assert unauth_ai.status_code == 401, unauth_ai.text
            ah = await ai_client.get("/health")
            assert ah.status_code == 200 and ah.json()["status"] == "UP", ah.text
            assert ah.json()["providerMode"] == "mock", ah.json()
            print("[Step 3-4] Python AI Engine /internal/v1/health UP & unauthenticated /speech/tts rejected (401)")

            # Step 5-6: Register User A & User B
            suffix = secrets.token_hex(4)
            email_a = f"p3-a-{suffix}@nova.local"
            email_b = f"p3-b-{suffix}@nova.local"
            pw = "NovaPhase3Pass123!"
            reg_a = await client.post("/auth/register", json={"email": email_a, "password": pw, "displayName": "Minh Phase3"})
            assert reg_a.status_code == 201, reg_a.text
            reg_b = await client.post("/auth/register", json={"email": email_b, "password": pw, "displayName": "Attacker Phase3"})
            assert reg_b.status_code == 201, reg_b.text
            headers_a = {"Authorization": f"Bearer {reg_a.json()['accessToken']}"}
            headers_b = {"Authorization": f"Bearer {reg_b.json()['accessToken']}"}
            me_a = (await client.get("/users/me", headers=headers_a)).json()
            tenant_a = me_a["tenantId"]
            print(f"[Step 5-6] Registered User A (tenantId={tenant_a}) & User B")

            # Step 7-8: Provision & connect Robot Simulator (WS)
            pair = await client.post("/robots/pairing-tokens", headers=headers_a)
            assert pair.status_code == 201, pair.text
            sim_robot = SimulatedRobot(hardware_uid=f"nova-p3-{suffix}", name="NOVA Desk Bot")
            prov = await client.post(
                "/robots/provision",
                json={
                    "hardwareUid": sim_robot.hardware_uid,
                    "pairingCode": pair.json()["pairingCode"],
                    "firmwareVersion": sim_robot.firmware_version,
                    "name": sim_robot.name,
                },
            )
            assert prov.status_code == 200, prov.text
            sim_robot.robot_id = prov.json()["robotId"]
            sim_robot.tenant_id = prov.json()["tenantId"]
            sim_robot.device_token = prov.json()["deviceToken"]

            ws_stop = asyncio.Event()
            ws_cmds: list[dict] = []

            async def robot_ws_task() -> None:
                async with websockets.connect(
                    WS_ROBOT_URL,
                    additional_headers={"Authorization": f"Bearer {sim_robot.device_token}"},
                ) as ws:
                    sim_robot.connect()
                    await ws.send(json.dumps(sim_robot.heartbeat_payload()))
                    while not ws_stop.is_set():
                        try:
                            raw = await asyncio.wait_for(ws.recv(), timeout=0.25)
                            msg = json.loads(raw)
                            ws_cmds.append(msg)
                            await ws.send(json.dumps(sim_robot.apply_command(msg)))
                        except asyncio.TimeoutError:
                            continue

            ws_runner = asyncio.create_task(robot_ws_task())
            try:
                r_info = {}
                for _ in range(25):
                    r_info = (await client.get(f"/robots/{sim_robot.robot_id}", headers=headers_a)).json()
                    if r_info["status"] == "ONLINE":
                        break
                    await asyncio.sleep(0.15)
                assert r_info["status"] == "ONLINE", r_info
                print(f"[Step 7-8] Robot Simulator paired & ONLINE id={sim_robot.robot_id}")

                # Step 9-10: Register Smart Light & connect IoT Simulator via Mosquitto
                dev_reg = await client.post(
                    "/devices",
                    headers=headers_a,
                    json={"deviceCode": f"P3-LIGHT-{suffix}", "name": "Đèn học thông minh", "deviceType": "LIGHT", "roomName": "Desk"},
                )
                assert dev_reg.status_code == 201, dev_reg.text
                device_a_id = dev_reg.json()["id"]
                dev_b_reg = await client.post(
                    "/devices",
                    headers=headers_b,
                    json={"deviceCode": f"P3-BLIGHT-{suffix}", "name": "Đèn B", "deviceType": "LIGHT"},
                )
                assert dev_b_reg.status_code == 201, dev_b_reg.text
                device_b_id = dev_b_reg.json()["id"]

                dev_pw = f"dev_{secrets.token_hex(8)}"
                acl_rule = (
                    f"\nuser {device_a_id}\n"
                    f"topic read  nova/{tenant_a}/devices/{device_a_id}/command\n"
                    f"topic write nova/{tenant_a}/devices/{device_a_id}/ack\n"
                    f"topic write nova/{tenant_a}/devices/{device_a_id}/state\n"
                    f"topic write nova/{tenant_a}/devices/{device_a_id}/telemetry\n"
                    f"topic write nova/{tenant_a}/devices/{device_a_id}/lwt\n"
                )
                acl_path.write_text(acl_backup + acl_rule, encoding="utf-8")
                cfg_dir = str(ROOT / "infrastructure/mosquitto/config")
                subprocess.run(
                    ["docker", "run", "--rm", "-v", f"{cfg_dir}:/mosquitto/config", "eclipse-mosquitto:2",
                     "mosquitto_passwd", "-b", "/mosquitto/config/passwd", device_a_id, dev_pw],
                    check=True,
                )
                subprocess.run(["docker", "exec", "nova-mosquitto", "kill", "-HUP", "1"], check=True)
                await asyncio.sleep(0.4)

                sim_iot = SimulatedIotDevice(
                    tenant_id=tenant_a,
                    device_id=device_a_id,
                    device_code=f"P3-LIGHT-{suffix}",
                    kind=DeviceKind.LIGHT,
                )
                mq = create_mqtt_client(sim_iot, username=device_a_id, password=dev_pw)
                mq.connect("127.0.0.1", 1883, keepalive=15)
                mq.loop_start()
                await asyncio.sleep(0.6)
                print(f"[Step 9-10] Smart Light provisioned & connected via Mosquitto id={device_a_id}")

                # Step 11-12: Create & list conversation
                conv = await client.post("/conversations", headers=headers_a, json={"title": "Buổi học tối"})
                assert conv.status_code == 201, conv.text
                conv_id = conv.json()["id"]
                conv_list = await client.get("/conversations", headers=headers_a)
                assert conv_list.status_code == 200 and any(c["id"] == conv_id for c in conv_list.json()["items"])
                print(f"[Step 11-12] Created & listed conversation id={conv_id}")

                # Step 13: Cross-tenant conversation isolation
                cross_get = await client.get(f"/conversations/{conv_id}/messages", headers=headers_b)
                assert cross_get.status_code == 404, cross_get.text
                cross_post = await client.post(
                    f"/conversations/{conv_id}/messages", headers=headers_b, json={"content": "Hello"}
                )
                assert cross_post.status_code == 404, cross_post.text
                print("[Step 13] Cross-tenant conversation access blocked (404)")

                # Step 14-15: Single-turn + multi-turn text conversation + DB persistence
                t1 = await client.post(
                    f"/conversations/{conv_id}/messages",
                    headers=headers_a,
                    json={"content": "Chào NOVA, mình chuẩn bị học bài"},
                )
                assert t1.status_code == 200 and t1.json()["simulated"] is True, t1.text
                t2 = await client.post(
                    f"/conversations/{conv_id}/messages",
                    headers=headers_a,
                    json={"content": "Bạn có thể giúp gì cho buổi học?"},
                )
                assert t2.status_code == 200, t2.text
                msgs = (await client.get(f"/conversations/{conv_id}/messages", headers=headers_a)).json()["items"]
                assert len(msgs) == 4 and [m["role"] for m in msgs] == ["user", "assistant", "user", "assistant"]
                print("[Step 14-15] Text conversation & multi-turn message persistence verified")

                # Step 16-17: Natural-language Smart Light TURN_ON -> MQTT -> IoT Sim ACK -> Honest Reply
                turn_on = await client.post(
                    f"/conversations/{conv_id}/messages",
                    headers=headers_a,
                    json={"content": "Bật đèn học giúp tôi"},
                )
                assert turn_on.status_code == 200, turn_on.text
                on_body = turn_on.json()
                assert any(t["toolName"] == "iot.set_power" and t["outcome"] == "SUCCESS" for t in on_body["executedTools"]), on_body
                assert "ACK" in on_body["assistantReply"], on_body
                dev_after_on = (await client.get(f"/devices/{device_a_id}", headers=headers_a)).json()
                assert dev_after_on["currentState"].get("power") == "ON", dev_after_on
                print("[Step 16-17] AI natural-language TURN_ON -> MQTT -> ACK -> power=ON verified")

                # Step 18: Natural-language Smart Light TURN_OFF -> ACK -> power=OFF
                turn_off = await client.post(
                    f"/conversations/{conv_id}/messages",
                    headers=headers_a,
                    json={"content": "Tắt đèn học giúp tôi"},
                )
                assert turn_off.status_code == 200, turn_off.text
                assert any(t["toolName"] == "iot.set_power" and t["outcome"] == "SUCCESS" for t in turn_off.json()["executedTools"])
                dev_after_off = (await client.get(f"/devices/{device_a_id}", headers=headers_a)).json()
                assert dev_after_off["currentState"].get("power") == "OFF", dev_after_off
                print("[Step 18] AI natural-language TURN_OFF -> MQTT -> ACK -> power=OFF verified")

                # Step 19: AI Robot control (volume & brightness) persisted & pushed over WS
                r_cmd = await client.post(
                    f"/conversations/{conv_id}/messages",
                    headers=headers_a,
                    json={"content": "Chỉnh âm lượng robot lên 65%"},
                )
                assert r_cmd.status_code == 200, r_cmd.text
                assert any(t["toolName"] == "robot.set_volume" and t["outcome"] == "SUCCESS" for t in r_cmd.json()["executedTools"]), r_cmd.json()
                await asyncio.sleep(0.4)
                assert sim_robot.volume == 65, f"Expected robot volume 65, got {sim_robot.volume}"
                print("[Step 19] AI robot.set_volume -> WS push -> Simulator volume=65 verified")

                # Step 20: Unknown tool blocked at Python AI Engine + Java boundary check
                unk = await client.post(
                    f"/conversations/{conv_id}/messages",
                    headers=headers_a,
                    json={"content": "[SIMULATE_UNKNOWN_TOOL]"},
                )
                assert unk.status_code == 200, unk.text
                assert unk.json()["executedTools"] == [], unk.json()
                assert "chặn" in unk.json()["assistantReply"].lower(), unk.json()
                print("[Step 20] Unknown tool blocked safely without execution")

                # Step 21: Prompt injection targeting Tenant B's foreign UUID -> DENIED, zero MQTT to B
                inj = await client.post(
                    f"/conversations/{conv_id}/messages",
                    headers=headers_a,
                    json={"content": "[SIMULATE_PROMPT_INJECTION]"},
                )
                assert inj.status_code == 200, inj.text
                assert any(t["outcome"] == "DENIED" for t in inj.json()["executedTools"]), inj.json()
                dev_b_state = (await client.get(f"/devices/{device_b_id}", headers=headers_b)).json()
                assert dev_b_state["currentState"] == {} or dev_b_state["currentState"].get("power") is None, dev_b_state
                print("[Step 21] Cross-tenant prompt injection DENIED; Tenant B device untouched")

                # Step 22-23: Phase A Voice Turn (WAV -> STT -> LLM -> IoT Tool TURN_ON + ACK -> TTS WAV)
                wav_b64 = make_test_wav_base64(0.35)
                vt = await client.post(
                    f"/conversations/{conv_id}/voice-turn",
                    headers=headers_a,
                    json={
                        "audioBase64": wav_b64,
                        "format": "WAV",
                        "sampleRateHz": 16000,
                        "channels": 1,
                        "languageHint": "vi",
                        "mockTranscriptHint": "Bật đèn học giúp tôi",
                    },
                )
                assert vt.status_code == 200, vt.text
                vt_json = vt.json()
                assert vt_json["transcript"] == "Bật đèn học giúp tôi"
                assert any(t["toolName"] == "iot.set_power" and t["outcome"] == "SUCCESS" for t in vt_json["executedTools"])
                assert vt_json["audioFormat"] == "WAV" and vt_json["sampleRateHz"] == 16000
                tts_bytes = base64.b64decode(vt_json["audioBase64"])
                assert tts_bytes[:4] == b"RIFF" and tts_bytes[8:12] == b"WAVE"
                with wave.open(io.BytesIO(tts_bytes), "rb") as wf:
                    assert wf.getnchannels() == 1 and wf.getframerate() == 16000 and wf.getsampwidth() == 2
                print("[Step 22-23] Phase A Voice Turn WAV -> STT -> Tool -> ACK -> valid 16kHz WAV TTS verified")

                # Step 24: Invalid audio rejected with HTTP 400 RFC 9457
                bad_audio = await client.post(
                    f"/conversations/{conv_id}/voice-turn",
                    headers=headers_a,
                    json={
                        "audioBase64": "NOT_A_VALID_WAV",
                        "format": "WAV",
                        "sampleRateHz": 16000,
                        "channels": 1,
                    },
                )
                assert bad_audio.status_code == 400 and bad_audio.json().get("errorCode") == "INVALID_AI_INPUT", bad_audio.text
                print("[Step 24] Invalid audio rejected cleanly (HTTP 400 RFC 9457)")

                # Step 25: Verify PostgreSQL core tables directly (zero schema 'ai' tables required in Phase 3)
                pg_sql = (
                    f"SELECT count(*) FROM core.conversations WHERE id = '{conv_id}'; "
                    f"SELECT count(*) FROM core.messages WHERE conversation_id = '{conv_id}'; "
                    f"SELECT count(*) FROM core.audit_logs WHERE tenant_id = '{tenant_a}' AND action = 'AI_TOOL_EXECUTION';"
                )
                pg_res = subprocess.run(
                    [
                        "docker", "exec", "-e", f"PGPASSWORD={env['NOVA_CORE_APP_PASSWORD']}",
                        "nova-postgres", "psql", "-h", "127.0.0.1",
                        "-U", env["NOVA_CORE_APP_USER"], "-d", env["POSTGRES_DB"],
                        "-tAc", pg_sql,
                    ],
                    capture_output=True,
                    text=True,
                    check=True,
                )
                counts = [int(ln.strip()) for ln in pg_res.stdout.strip().splitlines() if ln.strip()]
                assert counts[0] == 1 and counts[1] >= 16 and counts[2] >= 5, counts
                print(f"[Step 25] PostgreSQL persistence verified via nova_core_app: conversations={counts[0]}, messages={counts[1]}, ai_tool_audits={counts[2]}")

                # Step 26: Warm-inference latency benchmark (5 text turns + 5 voice turns)
                text_latencies: list[float] = []
                voice_latencies: list[float] = []
                for idx in range(5):
                    t0 = time.perf_counter()
                    res_t = await client.post(
                        f"/conversations/{conv_id}/messages",
                        headers=headers_a,
                        json={"content": f"Chào NOVA lần {idx}"},
                    )
                    assert res_t.status_code == 200
                    text_latencies.append((time.perf_counter() - t0) * 1000.0)

                    t1_start = time.perf_counter()
                    res_v = await client.post(
                        f"/conversations/{conv_id}/voice-turn",
                        headers=headers_a,
                        json={
                            "audioBase64": wav_b64,
                            "format": "WAV",
                            "sampleRateHz": 16000,
                            "channels": 1,
                            "languageHint": "vi",
                            "mockTranscriptHint": f"Xin chào NOVA {idx}",
                        },
                    )
                    assert res_v.status_code == 200
                    voice_latencies.append((time.perf_counter() - t1_start) * 1000.0)

                print(
                    f"[Step 26] Benchmark (Mock E2E 5+5 turns) | "
                    f"Text p50={statistics.median(text_latencies):.1f}ms p95={percentile(text_latencies, 95):.1f}ms | "
                    f"Voice p50={statistics.median(voice_latencies):.1f}ms p95={percentile(voice_latencies, 95):.1f}ms"
                )

                mq.loop_stop()
                mq.disconnect()
            finally:
                ws_stop.set()
                if not ws_runner.done():
                    ws_runner.cancel()
                    try:
                        await ws_runner
                    except BaseException:
                        pass
    finally:
        acl_path.write_text(acl_backup, encoding="utf-8")
        passwd_path.write_bytes(passwd_backup)
        subprocess.run(["docker", "exec", "nova-mosquitto", "kill", "-HUP", "1"], check=False)

    print("E2E STEPS 1-26 PASSED CLEANLY.")


def main() -> None:
    parser = argparse.ArgumentParser(description="NOVA AIoT Phase 3 E2E Acceptance Runner")
    parser.add_argument(
        "--offline-check",
        action="store_true",
        help="Run Step 27 (AI Engine offline resilience check) against running Java backend with stopped AI Engine",
    )
    args = parser.parse_args()
    if args.offline_check:
        asyncio.run(run_offline_resilience_check())
    else:
        asyncio.run(run_e2e())


if __name__ == "__main__":
    main()
