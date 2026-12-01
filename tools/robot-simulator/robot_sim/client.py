"""HTTP provisioning, WebSocket lifecycle, and interactive/deterministic CLI for Robot Simulator."""

from __future__ import annotations

import asyncio
import json
from typing import Any

import httpx
import websockets

from .state import RobotState, SimulatedRobot


async def pair_robot(
    api_base_url: str,
    robot: SimulatedRobot,
    pairing_code: str,
    timeout_s: float = 10.0,
) -> SimulatedRobot:
    """Provision simulated robot via POST /api/v1/robots/provision."""
    url = f"{api_base_url.rstrip('/')}/robots/provision"
    body = {
        "hardwareUid": robot.hardware_uid,
        "pairingCode": pairing_code,
        "firmwareVersion": robot.firmware_version,
        "name": robot.name,
    }
    async with httpx.AsyncClient(timeout=timeout_s) as client:
        resp = await client.post(url, json=body)
        resp.raise_for_status()
        data = resp.json()

    robot.robot_id = str(data["robotId"])
    robot.tenant_id = str(data["tenantId"])
    robot.device_token = str(data["deviceToken"])
    return robot


async def run_ws_session(
    ws_url: str,
    robot: SimulatedRobot,
    heartbeat_interval_s: float = 15.0,
    max_reconnects: int = 5,
    deterministic: bool = False,
) -> None:
    """Connect to backend WebSocket, send heartbeats, and handle incoming commands."""
    headers = {}
    if robot.device_token:
        headers["Authorization"] = f"Bearer {robot.device_token}"

    attempt = 0
    while attempt <= max_reconnects:
        try:
            async with websockets.connect(ws_url, additional_headers=headers) as ws:
                attempt = 0
                robot.connect()
                print(f"[CONNECTED] robot:{robot.name} (id={robot.robot_id or robot.hardware_uid})")

                if deterministic:
                    await ws.send(json.dumps(robot.heartbeat_payload()))
                    for st in (RobotState.LISTENING, RobotState.THINKING, RobotState.SPEAKING, RobotState.IDLE):
                        robot.set_state(st)
                        await ws.send(json.dumps(robot.heartbeat_payload()))
                    robot.disconnect()
                    print("[DISCONNECTED] deterministic run finished")
                    return

                async def heartbeat_loop() -> None:
                    while robot.connected:
                        await ws.send(json.dumps(robot.heartbeat_payload()))
                        await asyncio.sleep(heartbeat_interval_s)

                hb_task = asyncio.create_task(heartbeat_loop())
                try:
                    async for raw in ws:
                        msg = json.loads(raw)
                        ack = robot.apply_command(msg)
                        await ws.send(json.dumps(ack))
                        print(f"[ACK] commandId={ack['commandId']} status={ack['status']}")
                finally:
                    hb_task.cancel()
        except Exception as exc:
            robot.disconnect()
            attempt += 1
            if attempt > max_reconnects:
                raise RuntimeError(f"Robot Simulator exceeded max reconnects: {exc}") from exc
            backoff = min(2 ** attempt, 16)
            print(f"[RECONNECT] attempt={attempt} waiting={backoff}s ({exc})")
            await asyncio.sleep(backoff)


def run_deterministic_offline_demo(robot: SimulatedRobot) -> list[dict[str, Any]]:
    """Run a self-contained deterministic state cycle without network."""
    robot.connect()
    robot.apply_command({"commandId": "00000000-0000-4000-8000-000000000001", "action": "SET_VOLUME", "parameters": {"volume": 70}})
    robot.apply_command({"commandId": "00000000-0000-4000-8000-000000000002", "action": "SET_BRIGHTNESS", "parameters": {"brightness": 90}})
    for st in (RobotState.LISTENING, RobotState.THINKING, RobotState.SPEAKING, RobotState.IDLE):
        robot.set_state(st)
    robot.disconnect()
    return robot.event_log
