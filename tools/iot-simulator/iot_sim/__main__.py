"""CLI entrypoint for NOVA IoT Simulator."""

from __future__ import annotations

import argparse
import json
from datetime import datetime, timezone
from uuid import uuid4

from .devices import DeviceKind, SimulatedIotDevice
from .mqtt_client import run_mqtt_loop


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="NOVA AIoT MQTT Device Simulator (Phase 2)")
    parser.add_argument("--tenant-id", default="44444444-4444-4444-8444-444444444444")
    parser.add_argument("--device-id", default="22222222-2222-4222-8222-222222222222")
    parser.add_argument("--device-code", default="IoT-SIM-001")
    parser.add_argument("--kind", choices=[k.value for k in DeviceKind], default=DeviceKind.LIGHT.value)
    parser.add_argument("--broker-host", default="localhost")
    parser.add_argument("--broker-port", type=int, default=1883)
    parser.add_argument("--username", default="22222222-2222-4222-8222-222222222222")
    parser.add_argument("--password", default="")
    parser.add_argument("--telemetry-interval", type=float, default=10.0)
    parser.add_argument("--deterministic-cycles", type=int, default=None)
    parser.add_argument("--drop-ack", action="store_true", help="Simulate missing ACK timeout")
    parser.add_argument("--offline-demo", action="store_true", help="Run local deterministic Light/Sensor demo without broker")
    return parser


def run_offline_demo(device: SimulatedIotDevice) -> dict[str, object]:
    cmd = {
        "version": "1.0",
        "commandId": str(uuid4()),
        "deviceId": device.device_id,
        "action": "TURN_ON" if device.kind == DeviceKind.LIGHT else "SYNC_STATE",
        "issuedAt": datetime.now(timezone.utc).isoformat(),
        "ttlSeconds": 15,
    }
    ack = device.handle_command(cmd)
    telemetry = device.build_telemetry_payload(deterministic_step=1)
    return {
        "state": device.build_state_payload(),
        "ack": ack,
        "telemetry": telemetry,
    }


def main() -> None:
    args = build_parser().parse_args()
    device = SimulatedIotDevice(
        tenant_id=args.tenant_id,
        device_id=args.device_id,
        device_code=args.device_code,
        kind=DeviceKind(args.kind),
    )
    if args.offline_demo:
        print(json.dumps(run_offline_demo(device), indent=2))
        return

    run_mqtt_loop(
        device=device,
        broker_host=args.broker_host,
        broker_port=args.broker_port,
        username=args.username,
        password=args.password,
        telemetry_interval_s=args.telemetry_interval,
        deterministic_cycles=args.deterministic_cycles,
        drop_ack=args.drop_ack,
    )


if __name__ == "__main__":
    main()
