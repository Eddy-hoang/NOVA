"""Unit tests for NOVA Robot Simulator (deterministic & schema-compliant)."""

from __future__ import annotations

import json
import sys
from pathlib import Path

import jsonschema
import pytest

ROOT = Path(__file__).resolve().parents[3]
SIM_DIR = Path(__file__).resolve().parents[1]
if str(SIM_DIR) not in sys.path:
    sys.path.insert(0, str(SIM_DIR))

from robot_sim.client import run_deterministic_offline_demo  # noqa: E402
from robot_sim.state import RobotState, SimulatedRobot  # noqa: E402


def test_robot_state_transitions_and_offline_guard() -> None:
    robot = SimulatedRobot(hardware_uid="sim-uid-01")
    assert robot.state == RobotState.OFFLINE
    with pytest.raises(RuntimeError):
        robot.set_state(RobotState.LISTENING)

    robot.connect()
    assert robot.state == RobotState.IDLE
    robot.set_state(RobotState.LISTENING)
    robot.set_state(RobotState.THINKING)
    robot.set_state(RobotState.SPEAKING)
    robot.disconnect()
    assert robot.state == RobotState.OFFLINE


def test_robot_settings_commands_and_ack_validation() -> None:
    robot = SimulatedRobot(hardware_uid="sim-uid-02", robot_id="22222222-2222-4222-8222-222222222222")
    robot.connect()

    ack_ok = robot.apply_command({
        "commandId": "11111111-1111-4111-8111-111111111111",
        "action": "SET_VOLUME",
        "parameters": {"volume": 85},
    })
    assert ack_ok["status"] == "SUCCESS"
    assert robot.volume == 85

    ack_bad = robot.apply_command({
        "commandId": "11111111-1111-4111-8111-111111111112",
        "action": "SET_VOLUME",
        "parameters": {"volume": 150},
    })
    assert ack_bad["status"] == "REJECTED"
    assert ack_bad["errorCode"] == "INVALID_VOLUME"

    schema = json.loads((ROOT / "packages/protocol-specs/mqtt-ack.schema.json").read_text(encoding="utf-8"))
    jsonschema.Draft202012Validator(schema, format_checker=jsonschema.FormatChecker()).validate(ack_ok)


def test_ws_event_conforms_to_protocol_schema() -> None:
    robot = SimulatedRobot(
        hardware_uid="sim-uid-03",
        tenant_id="44444444-4444-4444-8444-444444444444",
    )
    event = robot.build_ws_event("ROBOT_EMOTION_CHANGED", {"state": "SPEAKING"})
    schema = json.loads((ROOT / "packages/protocol-specs/ws-event.schema.json").read_text(encoding="utf-8"))
    jsonschema.Draft202012Validator(schema, format_checker=jsonschema.FormatChecker()).validate(event)


def test_deterministic_offline_demo_sequence() -> None:
    robot = SimulatedRobot(hardware_uid="sim-det-01")
    events = run_deterministic_offline_demo(robot)
    assert events[0]["event"] == "CONNECTED"
    assert events[-1]["event"] == "DISCONNECTED"
    assert robot.volume == 70
    assert robot.brightness == 90
