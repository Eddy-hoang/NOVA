"""Unit tests for NOVA IoT Simulator (idempotency, TTL, error handling, JSON Schema compliance)."""

from __future__ import annotations

import json
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

import jsonschema

ROOT = Path(__file__).resolve().parents[3]
SIM_DIR = Path(__file__).resolve().parents[1]
if str(SIM_DIR) not in sys.path:
    sys.path.insert(0, str(SIM_DIR))

from iot_sim.devices import DeviceKind, SimulatedIotDevice  # noqa: E402


def _validate(schema_name: str, payload: dict) -> None:
    schema = json.loads((ROOT / "packages/protocol-specs" / schema_name).read_text(encoding="utf-8"))
    jsonschema.Draft202012Validator(schema, format_checker=jsonschema.FormatChecker()).validate(payload)


def test_smart_light_command_execution_and_idempotency() -> None:
    dev = SimulatedIotDevice(
        tenant_id="44444444-4444-4444-8444-444444444444",
        device_id="22222222-2222-4222-8222-222222222222",
        device_code="IoT-SIM-001",
        kind=DeviceKind.LIGHT,
    )
    now = datetime(2026, 12, 1, 15, 0, 0, tzinfo=timezone.utc)
    cmd = {
        "version": "1.0",
        "commandId": "11111111-1111-4111-8111-111111111111",
        "deviceId": dev.device_id,
        "action": "TURN_ON",
        "issuedAt": now.isoformat(),
        "ttlSeconds": 15,
    }
    _validate("mqtt-command.schema.json", cmd)
    ack1 = dev.handle_command(cmd, now=now)
    assert ack1["status"] == "SUCCESS"
    assert dev.power == "ON"
    _validate("mqtt-ack.schema.json", ack1)

    # Duplicate command after turning OFF externally must return cached ACK without turning ON again
    dev.power = "OFF"
    ack2 = dev.handle_command(cmd, now=now + timedelta(seconds=2))
    assert ack2 == ack1
    assert dev.power == "OFF"


def test_expired_command_is_rejected() -> None:
    dev = SimulatedIotDevice(
        tenant_id="44444444-4444-4444-8444-444444444444",
        device_id="22222222-2222-4222-8222-222222222222",
        device_code="IoT-SIM-001",
    )
    issued = datetime(2026, 12, 1, 15, 0, 0, tzinfo=timezone.utc)
    cmd = {
        "version": "1.0",
        "commandId": "11111111-1111-4111-8111-111111111199",
        "deviceId": dev.device_id,
        "action": "TURN_ON",
        "issuedAt": issued.isoformat(),
        "ttlSeconds": 10,
    }
    ack = dev.handle_command(cmd, now=issued + timedelta(seconds=25))
    assert ack["status"] == "REJECTED"
    assert ack["errorCode"] == "COMMAND_EXPIRED"
    assert dev.power == "OFF"
    _validate("mqtt-ack.schema.json", ack)


def test_invalid_payload_and_wrong_device_rejected() -> None:
    dev = SimulatedIotDevice(
        tenant_id="44444444-4444-4444-8444-444444444444",
        device_id="22222222-2222-4222-8222-222222222222",
        device_code="IoT-SIM-001",
    )
    ack = dev.handle_command({"version": "1.0", "deviceId": "other-device"})
    assert ack["status"] == "REJECTED"
    assert ack["errorCode"] == "INVALID_PAYLOAD"


def test_sensor_telemetry_conforms_to_schema() -> None:
    for kind in (DeviceKind.LIGHT, DeviceKind.TEMPERATURE_SENSOR, DeviceKind.HUMIDITY_SENSOR):
        dev = SimulatedIotDevice(
            tenant_id="44444444-4444-4444-8444-444444444444",
            device_id="22222222-2222-4222-8222-222222222222",
            device_code=f"SIM-{kind.value}",
            kind=kind,
        )
        telemetry = dev.build_telemetry_payload(deterministic_step=2)
        _validate("mqtt-telemetry.schema.json", telemetry)
