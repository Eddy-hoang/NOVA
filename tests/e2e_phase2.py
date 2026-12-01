"""
End-to-End 21-Step Acceptance Scenario for NOVA AIoT Phase 2 (M2.7).
Exercises live PostgreSQL, live Mosquitto, live Spring Boot Backend,
live Robot Simulator (WebSocket), and live IoT Simulator (MQTT).
"""

from __future__ import annotations

import asyncio
import json
import secrets
import shutil
import subprocess
import sys
import time
from pathlib import Path
from uuid import uuid4

import httpx
import paho.mqtt.client as mqtt
import websockets

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools/robot-simulator"))
sys.path.insert(0, str(ROOT / "tools/iot-simulator"))

from iot_sim.devices import DeviceKind, SimulatedIotDevice  # noqa: E402
from iot_sim.mqtt_client import create_mqtt_client  # noqa: E402
from robot_sim.state import SimulatedRobot  # noqa: E402

API_BASE = "http://127.0.0.1:8080/api/v1"
WS_ROBOT_URL = "ws://127.0.0.1:8080/ws/robot"


def load_env() -> dict[str, str]:
    env: dict[str, str] = {}
    for line in (ROOT / ".env").read_text(encoding="utf-8").splitlines():
        if "=" in line and not line.startswith("#"):
            k, v = line.split("=", 1)
            env[k] = v
    return env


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
    print("[Step 1] Containers healthy:", out.replace("\n", " | "))


async def run_e2e() -> None:
    env = load_env()
    check_containers_healthy()

    acl_path = ROOT / "infrastructure/mosquitto/config/acl.conf"
    passwd_path = ROOT / "infrastructure/mosquitto/config/passwd"
    acl_backup = acl_path.read_text(encoding="utf-8")
    passwd_backup = passwd_path.read_bytes()

    try:
        async with httpx.AsyncClient(base_url=API_BASE, timeout=15.0) as client:
            # Step 2: Health check
            h = await client.get("/health")
            assert h.status_code == 200 and h.json()["status"] == "UP", h.text
            print("[Step 2] Spring Boot /api/v1/health UP")

            # Step 3: Register user A & attacker B
            suffix = secrets.token_hex(4)
            email_a = f"e2e-a-{suffix}@nova.local"
            email_b = f"e2e-b-{suffix}@nova.local"
            pw = "NovaE2ePassword123!"
            reg_a = await client.post("/auth/register", json={"email": email_a, "password": pw, "displayName": "Minh E2E"})
            assert reg_a.status_code == 201, reg_a.text
            reg_b = await client.post("/auth/register", json={"email": email_b, "password": pw, "displayName": "Attacker E2E"})
            assert reg_b.status_code == 201, reg_b.text
            token_b = reg_b.json()["accessToken"]
            print("[Step 3] Registered User A & User B")

            # Step 4: Login User A
            login_a = await client.post("/auth/login", json={"email": email_a, "password": pw})
            assert login_a.status_code == 200, login_a.text
            token_a = login_a.json()["accessToken"]
            headers_a = {"Authorization": f"Bearer {token_a}"}
            headers_b = {"Authorization": f"Bearer {token_b}"}
            me_a = (await client.get("/users/me", headers=headers_a)).json()
            tenant_a = me_a["tenantId"]
            print(f"[Step 4] Logged in User A (tenantId={tenant_a})")

            # Step 5: Create pairing session
            pair = await client.post("/robots/pairing-tokens", headers=headers_a)
            assert pair.status_code == 201, pair.text
            pairing_code = pair.json()["pairingCode"]
            print(f"[Step 5] Created pairing session code={pairing_code}")

            # Step 6: Provision Robot Simulator
            sim_robot = SimulatedRobot(hardware_uid=f"nova-e2e-{suffix}", name="NOVA E2E Desk Robot")
            prov = await client.post(
                "/robots/provision",
                json={
                    "hardwareUid": sim_robot.hardware_uid,
                    "pairingCode": pairing_code,
                    "firmwareVersion": sim_robot.firmware_version,
                    "name": sim_robot.name,
                },
            )
            assert prov.status_code == 200, prov.text
            prov_data = prov.json()
            sim_robot.robot_id = prov_data["robotId"]
            sim_robot.tenant_id = prov_data["tenantId"]
            sim_robot.device_token = prov_data["deviceToken"]
            print(f"[Step 6] Provisioned Robot Simulator id={sim_robot.robot_id}")

            # Step 7-11: Connect Robot Simulator via WebSocket, check Online, update settings, verify ACK
            ws_stop = asyncio.Event()
            received_ws_cmds: list[dict] = []

            async def robot_ws_task() -> None:
                async with websockets.connect(
                    WS_ROBOT_URL,
                    additional_headers={"Authorization": f"Bearer {sim_robot.device_token}"},
                ) as ws:
                    sim_robot.connect()
                    await ws.send(json.dumps(sim_robot.heartbeat_payload()))
                    while not ws_stop.is_set():
                        try:
                            raw = await asyncio.wait_for(ws.recv(), timeout=0.3)
                            msg = json.loads(raw)
                            received_ws_cmds.append(msg)
                            ack = sim_robot.apply_command(msg)
                            await ws.send(json.dumps(ack))
                        except asyncio.TimeoutError:
                            continue

            ws_runner = asyncio.create_task(robot_ws_task())
            try:
                # Step 8: Wait for ONLINE
                for _ in range(20):
                    r = (await client.get(f"/robots/{sim_robot.robot_id}", headers=headers_a)).json()
                    if r["status"] == "ONLINE":
                        break
                    await asyncio.sleep(0.15)
                assert r["status"] == "ONLINE", f"Robot did not transition to ONLINE: {r}"
                print("[Step 7-8] Robot Simulator connected & backend status=ONLINE")

                # Step 9-11: Update volume & brightness from REST API -> WS -> ACK -> Backend DB
                upd = await client.patch(
                    f"/robots/{sim_robot.robot_id}/settings",
                    headers=headers_a,
                    json={"volume": 75, "brightness": 88},
                )
                assert upd.status_code == 200 and upd.json()["volume"] == 75 and upd.json()["brightness"] == 88
                await asyncio.sleep(0.5)
                assert len(received_ws_cmds) >= 2, f"Expected WS commands on Robot Sim, got {received_ws_cmds}"
                assert sim_robot.volume == 75 and sim_robot.brightness == 88
                events = (await client.get(f"/robots/{sim_robot.robot_id}/events", headers=headers_a)).json()["items"]
                assert any(e["eventType"] == "ROBOT_COMMAND_ACK" for e in events), events
                print("[Step 9-11] Robot settings updated, WS commands received, ACK recorded in backend")

                # Step 12-18: Register Smart Light, provision Mosquitto ACL/passwd, run IoT Simulator, send TURN_ON -> ACK
                dev_reg = await client.post(
                    "/devices",
                    headers=headers_a,
                    json={"deviceCode": f"IoT-SIM-{suffix}", "name": "Study Light", "deviceType": "LIGHT", "roomName": "Desk"},
                )
                assert dev_reg.status_code == 201, dev_reg.text
                device_id = dev_reg.json()["id"]
                dev_pw = f"dev_{secrets.token_hex(8)}"

                # Add explicit tenant+device ACL rule & password and reload Mosquitto
                acl_rule = (
                    f"\nuser {device_id}\n"
                    f"topic read  nova/{tenant_a}/devices/{device_id}/command\n"
                    f"topic write nova/{tenant_a}/devices/{device_id}/ack\n"
                    f"topic write nova/{tenant_a}/devices/{device_id}/state\n"
                    f"topic write nova/{tenant_a}/devices/{device_id}/telemetry\n"
                    f"topic write nova/{tenant_a}/devices/{device_id}/lwt\n"
                )
                acl_path.write_text(acl_backup + acl_rule, encoding="utf-8")
                cfg_dir = str(ROOT / "infrastructure/mosquitto/config")
                subprocess.run(
                    ["docker", "run", "--rm", "-v", f"{cfg_dir}:/mosquitto/config", "eclipse-mosquitto:2",
                     "mosquitto_passwd", "-b", "/mosquitto/config/passwd", device_id, dev_pw],
                    check=True,
                )
                subprocess.run(["docker", "exec", "nova-mosquitto", "kill", "-HUP", "1"], check=True)
                await asyncio.sleep(0.4)

                sim_iot = SimulatedIotDevice(
                    tenant_id=tenant_a,
                    device_id=device_id,
                    device_code=f"IoT-SIM-{suffix}",
                    kind=DeviceKind.LIGHT,
                )
                mq = create_mqtt_client(sim_iot, username=device_id, password=dev_pw)
                mq.connect("127.0.0.1", 1883, keepalive=15)
                mq.loop_start()
                await asyncio.sleep(0.6)

                idem_key = str(uuid4())
                cmd_resp = await client.post(
                    f"/devices/{device_id}/commands",
                    headers={**headers_a, "X-Idempotency-Key": idem_key},
                    json={"action": "TURN_ON"},
                )
                assert cmd_resp.status_code == 202, cmd_resp.text
                command_id = cmd_resp.json()["commandId"]
                print(f"[Step 13-16] Dispatched TURN_ON commandId={command_id} via Mosquitto")

                # Poll for ACKNOWLEDGED & power=ON
                cmd_status = None
                for _ in range(30):
                    st = (await client.get(f"/devices/{device_id}/commands/{command_id}", headers=headers_a)).json()
                    cmd_status = st["status"]
                    if cmd_status == "ACKNOWLEDGED":
                        break
                    await asyncio.sleep(0.2)
                assert cmd_status == "ACKNOWLEDGED", f"Command not acknowledged: {cmd_status}"
                dev_state = (await client.get(f"/devices/{device_id}", headers=headers_a)).json()
                assert dev_state["currentState"].get("power") == "ON", dev_state
                assert dev_state["connectivityStatus"] == "ONLINE", dev_state
                print("[Step 17-18] IoT Simulator executed TURN_ON, sent ACK, backend state power=ON & ONLINE")

                # Step 19: Verify real rows in PostgreSQL
                sql = (
                    f"SELECT count(*) FROM core.users WHERE tenant_id = '{tenant_a}'; "
                    f"SELECT count(*) FROM core.robots WHERE id = '{sim_robot.robot_id}'; "
                    f"SELECT count(*) FROM core.device_settings WHERE robot_id = '{sim_robot.robot_id}'; "
                    f"SELECT count(*) FROM core.iot_devices WHERE id = '{device_id}'; "
                    f"SELECT status FROM core.device_commands WHERE id = '{command_id}'; "
                    f"SELECT count(*) FROM core.audit_logs WHERE tenant_id = '{tenant_a}';"
                )
                pg_res = subprocess.run(
                    [
                        "docker", "exec", "-e", f"PGPASSWORD={env['NOVA_CORE_APP_PASSWORD']}",
                        "nova-postgres", "psql", "-h", "127.0.0.1",
                        "-U", env["NOVA_CORE_APP_USER"], "-d", env["POSTGRES_DB"],
                        "-tAc", sql,
                    ],
                    capture_output=True,
                    text=True,
                    check=True,
                )
                pg_lines = [ln.strip() for ln in pg_res.stdout.strip().splitlines() if ln.strip()]
                assert pg_lines == ["1", "1", "1", "1", "ACKNOWLEDGED", pg_lines[-1]] and int(pg_lines[-1]) >= 4, pg_lines
                print("[Step 19] Verified PostgreSQL core rows via nova_core_app:", pg_lines)

                # Step 20: Unauthorized user B blocked (403 on IoT device, 404 on Robot)
                bad_cmd = await client.post(
                    f"/devices/{device_id}/commands",
                    headers={**headers_b, "X-Idempotency-Key": str(uuid4())},
                    json={"action": "TURN_OFF"},
                )
                assert bad_cmd.status_code == 403, bad_cmd.text
                bad_robot = await client.get(f"/robots/{sim_robot.robot_id}", headers=headers_b)
                assert bad_robot.status_code == 404, bad_robot.text
                print("[Step 20] Unauthorized cross-tenant access blocked (403 IoT / 404 Robot)")

                # Step 21: Disconnect Robot Simulator & abruptly drop IoT Simulator TCP socket to trigger LWT -> OFFLINE
                ws_stop.set()
                await ws_runner
                # Abrupt socket close triggers broker LWT on nova/{tenant_a}/devices/{device_id}/lwt
                mq.loop_stop()
                sock = mq.socket()
                if sock is not None:
                    sock.close()

                for _ in range(30):
                    r_off = (await client.get(f"/robots/{sim_robot.robot_id}", headers=headers_a)).json()
                    d_off = (await client.get(f"/devices/{device_id}", headers=headers_a)).json()
                    if r_off["status"] == "OFFLINE" and d_off["connectivityStatus"] == "OFFLINE":
                        break
                    await asyncio.sleep(0.2)
                assert r_off["status"] == "OFFLINE", r_off
                assert d_off["connectivityStatus"] == "OFFLINE", d_off
                print("[Step 21] Verified OFFLINE transition for both Robot (WS close) & IoT Device (LWT)")
            finally:
                ws_stop.set()
                if not ws_runner.done():
                    ws_runner.cancel()
                    try:
                        await ws_runner
                    except BaseException:
                        pass
    finally:
        # Restore original Mosquitto acl.conf and passwd and reload broker
        acl_path.write_text(acl_backup, encoding="utf-8")
        passwd_path.write_bytes(passwd_backup)
        subprocess.run(["docker", "exec", "nova-mosquitto", "kill", "-HUP", "1"], check=False)

    print("ALL 21 E2E ACCEPTANCE STEPS PASSED.")


if __name__ == "__main__":
    asyncio.run(run_e2e())
