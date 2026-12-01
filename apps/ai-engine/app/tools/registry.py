"""Allowlisted Phase 3/3.1 tool registry and strict argument validator."""

from __future__ import annotations

from typing import Any

from pydantic import BaseModel, ValidationError

from .schemas import (
    IotGetDeviceStatusArgs,
    IotListDevicesArgs,
    IotSetPowerArgs,
    RobotGetStatusArgs,
    RobotSetBrightnessArgs,
    RobotSetVolumeArgs,
)

TOOL_SCHEMA_MAP: dict[str, type[BaseModel]] = {
    "iot.list_devices": IotListDevicesArgs,
    "iot.get_device_status": IotGetDeviceStatusArgs,
    "iot.set_power": IotSetPowerArgs,
    "robot.get_status": RobotGetStatusArgs,
    "robot.set_volume": RobotSetVolumeArgs,
    "robot.set_brightness": RobotSetBrightnessArgs,
}

TOOL_DESCRIPTIONS: dict[str, str] = {
    "iot.list_devices": "List all IoT devices belonging to the current tenant.",
    "iot.get_device_status": "Get connectivity and current state for one owned IoT device by deviceId.",
    "iot.set_power": "Turn an owned smart IoT device ON (power=true) or OFF (power=false).",
    "robot.get_status": "Get online status, volume, and brightness for an owned NOVA desk robot.",
    "robot.set_volume": "Set NOVA desk robot speaker volume (0..100).",
    "robot.set_brightness": "Set NOVA desk robot screen brightness (0..100).",
}


def get_allowed_tool_descriptions() -> list[dict[str, Any]]:
    return [
        {
            "name": name,
            "description": TOOL_DESCRIPTIONS.get(name, name),
            "parameters": model.model_json_schema(),
        }
        for name, model in TOOL_SCHEMA_MAP.items()
    ]


def validate_tool_call(tool_name: str, arguments: dict[str, Any]) -> dict[str, Any] | None:
    """Return normalized typed arguments if valid and allowlisted; else None."""
    model = TOOL_SCHEMA_MAP.get(tool_name)
    if model is None:
        return None
    try:
        parsed = model.model_validate(arguments)
        return parsed.model_dump(mode="json")
    except ValidationError:
        return None
