"""CLI entrypoint for NOVA Robot Simulator."""

from __future__ import annotations

import argparse
import asyncio
import json

from .client import pair_robot, run_deterministic_offline_demo, run_ws_session
from .state import RobotState, SimulatedRobot


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="NOVA AIoT Robot Simulator (Phase 2)")
    parser.add_argument("--hardware-uid", default="nova-sim-001")
    parser.add_argument("--name", default="NOVA Desk Robot Sim")
    parser.add_argument("--api-url", default="http://localhost:8080/api/v1")
    parser.add_argument("--ws-url", default="ws://localhost:8080/ws/robot")
    parser.add_argument("--pairing-code", default=None)
    parser.add_argument("--device-token", default=None)
    parser.add_argument("--deterministic", action="store_true", help="Run deterministic sequence and exit")
    parser.add_argument("--offline-demo", action="store_true", help="Run local deterministic state demo without network")
    parser.add_argument("--interactive", action="store_true", help="Interactive local state/settings console")
    return parser


def run_interactive(robot: SimulatedRobot) -> None:
    robot.connect()
    print(f"Interactive Robot Simulator ({robot.name}) — commands: state <STATE>, vol <0-100>, bri <0-100>, status, quit")
    while True:
        try:
            raw = input("robot> ").strip()
        except EOFError:
            break
        if not raw:
            continue
        parts = raw.split()
        cmd = parts[0].lower()
        if cmd in {"quit", "exit"}:
            robot.disconnect()
            break
        if cmd == "status":
            print(json.dumps(robot.heartbeat_payload(), indent=2))
        elif cmd == "state" and len(parts) == 2:
            try:
                robot.set_state(RobotState(parts[1].upper()))
                print(f"[STATE] {robot.state.value}")
            except Exception as exc:
                print(f"[ERROR] {exc}")
        elif cmd == "vol" and len(parts) == 2:
            print(json.dumps(robot.apply_command({"action": "SET_VOLUME", "parameters": {"volume": int(parts[1])}})))
        elif cmd == "bri" and len(parts) == 2:
            print(json.dumps(robot.apply_command({"action": "SET_BRIGHTNESS", "parameters": {"brightness": int(parts[1])}})))
        else:
            print("Unknown command.")


async def async_main(args: argparse.Namespace) -> None:
    robot = SimulatedRobot(
        hardware_uid=args.hardware_uid,
        name=args.name,
        device_token=args.device_token,
    )
    if args.offline_demo:
        events = run_deterministic_offline_demo(robot)
        print(json.dumps(events, indent=2))
        return
    if args.interactive:
        run_interactive(robot)
        return
    if args.pairing_code:
        await pair_robot(args.api_url, robot, args.pairing_code)
        print(f"[PAIRED] robotId={robot.robot_id} tenantId={robot.tenant_id}")
    await run_ws_session(args.ws_url, robot, deterministic=args.deterministic)


def main() -> None:
    parser = build_parser()
    args = parser.parse_args()
    asyncio.run(async_main(args))


if __name__ == "__main__":
    main()
