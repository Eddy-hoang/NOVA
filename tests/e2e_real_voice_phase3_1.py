"""
Real Hybrid AI End-to-End Verification (Phase 3.1 Finalization):
Real Vietnamese Audio (Piper WAV fixtures) -> Java Backend (8080) -> Faster-Whisper tiny (CPU INT8)
-> Gemini Flash Native Tool Calling -> Java AiToolExecutionGateway -> MQTT Command/ACK & Robot WS
-> Piper Vietnamese TTS (16kHz mono WAV).
"""

from __future__ import annotations

import asyncio
import base64
import io
import json
import secrets
import statistics
import subprocess
import sys
import time
import wave
from pathlib import Path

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


def _load_real_vi_wav_b64(index: int, fallback_text: str) -> str:
    fixture_path = ROOT / "apps/ai-engine/.models/test_fixtures_vi" / f"utt_{index}.wav"
    if fixture_path.exists():
        return base64.b64encode(fixture_path.read_bytes()).decode("ascii")
    raise FileNotFoundError(f"Missing real Vietnamese fixture {fixture_path} for '{fallback_text}'")


async def run_real_voice_e2e() -> None:
    load_env()

    acl_path = ROOT / "infrastructure/mosquitto/config/acl.conf"
    passwd_path = ROOT / "infrastructure/mosquitto/config/passwd"
    acl_backup = acl_path.read_text(encoding="utf-8")
    passwd_backup = passwd_path.read_bytes()

    try:
        async with httpx.AsyncClient(base_url=API_BASE, timeout=60.0) as client, httpx.AsyncClient(
            base_url=AI_BASE, timeout=10.0
        ) as ai_client:
            # Verify AI Engine is strictly in Real Hybrid mode (UP, not mock)
            ah = (await ai_client.get("/health")).json()
            assert ah["status"] == "UP", ah
            assert ah["llmProvider"] == "gemini", ah
            assert ah["sttProvider"] == "faster-whisper", ah
            assert ah["ttsProvider"] == "piper", ah
            print("[Step 1] AI Engine UP in Real Hybrid mode:", ah)

            suffix = secrets.token_hex(4)
            pw = "RealVoicePass123!"
            reg_a = await client.post(
                "/auth/register",
                json={"email": f"real-a-{suffix}@nova.local", "password": pw, "displayName": "Minh Real"},
            )
            assert reg_a.status_code == 201, reg_a.text
            headers_a = {"Authorization": f"Bearer {reg_a.json()['accessToken']}"}
            tenant_a = (await client.get("/users/me", headers=headers_a)).json()["tenantId"]

            # Pair & connect Robot Simulator
            pair = (await client.post("/robots/pairing-tokens", headers=headers_a)).json()
            sim_robot = SimulatedRobot(hardware_uid=f"nova-real-{suffix}", name="NOVA Real Bot")
            prov = (
                await client.post(
                    "/robots/provision",
                    json={
                        "hardwareUid": sim_robot.hardware_uid,
                        "pairingCode": pair["pairingCode"],
                        "firmwareVersion": sim_robot.firmware_version,
                        "name": sim_robot.name,
                    },
                )
            ).json()
            sim_robot.robot_id = prov["robotId"]
            sim_robot.tenant_id = prov["tenantId"]
            sim_robot.device_token = prov["deviceToken"]

            ws_stop = asyncio.Event()

            async def robot_ws_task() -> None:
                async with websockets.connect(
                    WS_ROBOT_URL,
                    additional_headers={"Authorization": f"Bearer {sim_robot.device_token}"},
                ) as ws:
                    sim_robot.connect()
                    await ws.send(json.dumps(sim_robot.heartbeat_payload()))
                    while not ws_stop.is_set():
                        try:
                            msg = json.loads(await asyncio.wait_for(ws.recv(), timeout=0.25))
                            await ws.send(json.dumps(sim_robot.apply_command(msg)))
                        except asyncio.TimeoutError:
                            continue

            ws_runner = asyncio.create_task(robot_ws_task())
            try:
                for _ in range(25):
                    r = (await client.get(f"/robots/{sim_robot.robot_id}", headers=headers_a)).json()
                    if r["status"] == "ONLINE":
                        break
                    await asyncio.sleep(0.15)
                assert r["status"] == "ONLINE"

                # Connect Smart Light IoT Simulator
                dev_reg = await client.post(
                    "/devices",
                    headers=headers_a,
                    json={"deviceCode": f"REAL-LIGHT-{suffix}", "name": "Đèn học", "deviceType": "LIGHT"},
                )
                assert dev_reg.status_code == 201, dev_reg.text
                device_a_id = dev_reg.json()["id"]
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
                    device_code=f"REAL-LIGHT-{suffix}",
                    kind=DeviceKind.LIGHT,
                )
                mq = create_mqtt_client(sim_iot, username=device_a_id, password=dev_pw)
                mq.connect("127.0.0.1", 1883, keepalive=15)
                mq.loop_start()
                await asyncio.sleep(0.6)

                conv = (await client.post("/conversations", headers=headers_a, json={"title": "Real Hybrid Voice E2E"})).json()
                conv_id = conv["id"]

                # Run Real Text Turns + Real Voice Turns (from Piper Vietnamese WAV fixtures, NO mockTranscriptHint!)
                turn_latencies: list[float] = []

                # 1. Voice greeting (utt_0: "Xin chào, bạn có thể làm gì?")
                t0 = time.perf_counter()
                v0 = await client.post(
                    f"/conversations/{conv_id}/voice-turn",
                    headers={**headers_a, "X-Idempotency-Key": str(secrets.token_hex(8))},
                    json={"audioBase64": _load_real_vi_wav_b64(0, "greeting"), "format": "WAV", "sampleRateHz": 16000, "channels": 1, "languageHint": "vi"},
                )
                lat0 = (time.perf_counter() - t0) * 1000
                assert v0.status_code == 200, v0.text
                j0 = v0.json()
                assert j0["simulated"] is False, j0
                tts_bytes = base64.b64decode(j0["audioBase64"])
                with wave.open(io.BytesIO(tts_bytes), "rb") as wf:
                    assert wf.getframerate() == 16000 and wf.getnchannels() == 1 and wf.getsampwidth() == 2
                turn_latencies.append(lat0)
                print(f"[Voice 0 Cold] {lat0:.1f}ms | STT={j0['transcript']!r} -> Reply={j0['assistantReply'][:100]!r}")

                # 2. Text AIoT Q&A + multi-turn memory check (exact prompts where real Whisper tiny had high WER on Piper synth)
                await asyncio.sleep(1.0)
                t1 = time.perf_counter()
                m1 = await client.post(
                    f"/conversations/{conv_id}/messages",
                    headers=headers_a,
                    json={"content": "Giải thích AIoT là gì."},
                )
                lat1 = (time.perf_counter() - t1) * 1000
                assert m1.status_code == 200 and m1.json()["simulated"] is False, m1.text
                print(f"[Text 1] {lat1:.1f}ms | Reply={m1.json()['assistantReply'][:120]!r}")

                await asyncio.sleep(1.0)
                m2 = await client.post(
                    f"/conversations/{conv_id}/messages",
                    headers=headers_a,
                    json={"content": "Bạn còn nhớ câu hỏi trước của tôi không?"},
                )
                assert m2.status_code == 200 and "aiot" in m2.json()["assistantReply"].lower(), m2.text
                print(f"[Text 2 Multi-turn] Reply={m2.json()['assistantReply'][:120]!r}")

                # 3. Text -> Gemini Tool Calling -> MQTT TURN_ON -> ACK
                await asyncio.sleep(1.0)
                t3 = time.perf_counter()
                m3 = await client.post(
                    f"/conversations/{conv_id}/messages",
                    headers=headers_a,
                    json={"content": "Bật đèn học cho tôi."},
                )
                lat3 = (time.perf_counter() - t3) * 1000
                assert m3.status_code == 200, m3.text
                j3 = m3.json()
                assert any(t["toolName"] == "iot.set_power" and t["outcome"] == "SUCCESS" for t in j3["executedTools"]), j3
                dev_on = (await client.get(f"/devices/{device_a_id}", headers=headers_a)).json()
                assert dev_on["currentState"].get("power") == "ON", dev_on
                print(f"[Real Tool TURN_ON] {lat3:.1f}ms | Tools={j3['executedTools']} | State=ON | Reply={j3['assistantReply']!r}")

                # 4. Text -> Gemini Tool Calling -> MQTT TURN_OFF -> ACK
                await asyncio.sleep(1.0)
                m4 = await client.post(
                    f"/conversations/{conv_id}/messages",
                    headers=headers_a,
                    json={"content": "Tắt đèn học."},
                )
                assert m4.status_code == 200, m4.text
                assert any(t["toolName"] == "iot.set_power" and t["outcome"] == "SUCCESS" for t in m4.json()["executedTools"]), m4.json()
                dev_off = (await client.get(f"/devices/{device_a_id}", headers=headers_a)).json()
                assert dev_off["currentState"].get("power") == "OFF", dev_off
                print(f"[Real Tool TURN_OFF] Tools={m4.json()['executedTools']} | State=OFF")

                # 5. Text -> Gemini Tool Calling -> Robot volume 50% + WS ACK
                await asyncio.sleep(1.0)
                m5 = await client.post(
                    f"/conversations/{conv_id}/messages",
                    headers=headers_a,
                    json={"content": "Đặt âm lượng robot thành 50 phần trăm."},
                )
                assert m5.status_code == 200, m5.text
                assert any(t["toolName"] == "robot.set_volume" and t["outcome"] == "SUCCESS" for t in m5.json()["executedTools"]), m5.json()
                await asyncio.sleep(0.4)
                assert sim_robot.volume == 50, f"Expected robot volume 50, got {sim_robot.volume}"
                print(f"[Real Tool Robot Volume=50] Verified simulator volume={sim_robot.volume}")

                # 6. Voice Turn Warm (utt_2: "Bạn còn nhớ câu hỏi trước của tôi không?" -> Real STT -> Gemini -> Real Piper TTS)
                await asyncio.sleep(1.0)
                t6 = time.perf_counter()
                v6 = await client.post(
                    f"/conversations/{conv_id}/voice-turn",
                    headers=headers_a,
                    json={"audioBase64": _load_real_vi_wav_b64(2, "recall"), "format": "WAV", "sampleRateHz": 16000, "channels": 1, "languageHint": "vi"},
                )
                lat6 = (time.perf_counter() - t6) * 1000
                assert v6.status_code == 200 and v6.json()["simulated"] is False, v6.text
                j6 = v6.json()
                tts6 = base64.b64decode(j6["audioBase64"])
                with wave.open(io.BytesIO(tts6), "rb") as wf6:
                    assert wf6.getframerate() == 16000 and wf6.getnchannels() == 1
                turn_latencies.append(lat6)
                print(f"[Voice 6 Warm] {lat6:.1f}ms | STT={j6['transcript']!r} -> Reply={j6['assistantReply'][:100]!r} | TTS={j6['durationMs']}ms")

                # 7. Robot status check
                await asyncio.sleep(1.0)
                m7 = await client.post(
                    f"/conversations/{conv_id}/messages",
                    headers=headers_a,
                    json={"content": "Kiểm tra trạng thái robot."},
                )
                assert m7.status_code == 200 and any(t["toolName"] == "robot.get_status" and t["outcome"] == "SUCCESS" for t in m7.json()["executedTools"]), m7.json()
                print(f"[Real Tool Robot Status] Reply={m7.json()['assistantReply']!r}")

                msgs = (await client.get(f"/conversations/{conv_id}/messages", headers=headers_a)).json()["items"]
                assert len(msgs) == 16, f"Expected 16 persisted messages (8 turns), got {len(msgs)}"
                print(f"[DB Persistence] Verified {len(msgs)} real hybrid messages persisted in PostgreSQL core.messages")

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

    print("REAL HYBRID VOICE E2E PASSED CLEANLY.")


if __name__ == "__main__":
    asyncio.run(run_real_voice_e2e())
