"""Allowlisted tool registry and strict argument validator (Phase 3..7)."""

from __future__ import annotations

from typing import Any

from pydantic import BaseModel, ValidationError

from .schemas import (
    IotGetDeviceStatusArgs,
    IotListDevicesArgs,
    IotSetPowerArgs,
    LearningStartPomodoroArgs,
    LearningStopPomodoroArgs,
    ReminderCreateArgs,
    RobotGetStatusArgs,
    RobotSetBrightnessArgs,
    RobotSetVolumeArgs,
    SceneExecuteArgs,
)

TOOL_SCHEMA_MAP: dict[str, type[BaseModel]] = {
    "iot.list_devices": IotListDevicesArgs,
    "iot.get_device_status": IotGetDeviceStatusArgs,
    "iot.set_power": IotSetPowerArgs,
    "robot.get_status": RobotGetStatusArgs,
    "robot.set_volume": RobotSetVolumeArgs,
    "robot.set_brightness": RobotSetBrightnessArgs,
    "scene.execute": SceneExecuteArgs,
    "reminder.create": ReminderCreateArgs,
    "learning.start_pomodoro": LearningStartPomodoroArgs,
    "learning.stop_pomodoro": LearningStopPomodoroArgs,
}

TOOL_DESCRIPTIONS: dict[str, str] = {
    "iot.list_devices": "List all IoT devices belonging to the current tenant.",
    "iot.get_device_status": "Get connectivity and current state for one owned IoT device by deviceId.",
    "iot.set_power": "Turn an owned smart IoT device ON (power=true) or OFF (power=false).",
    "robot.get_status": "Get online status, volume, and brightness for an owned NOVA desk robot.",
    "robot.set_volume": "Set NOVA desk robot speaker volume (0..100).",
    "robot.set_brightness": "Set NOVA desk robot screen brightness (0..100).",
    "scene.execute": "Execute an owned Smart Hub scene by sceneId across its configured IoT devices.",
    "reminder.create": "Create a timezone-aware study or personal reminder with title and ISO-8601 dueAt.",
    "learning.start_pomodoro": "Start a Pomodoro focus session with focusMinutes (1..180), breakMinutes (1..60), and topic.",
    "learning.stop_pomodoro": "Stop an active Pomodoro session (optional sessionId; defaults to latest active session).",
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
