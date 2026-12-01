"""Deterministic state machine and command handler for NOVA Robot Simulator."""

from __future__ import annotations

from dataclasses import dataclass, field
from datetime import datetime, timezone
from enum import Enum
from typing import Any
from uuid import UUID, uuid4


class RobotState(str, Enum):
    IDLE = "IDLE"
    LISTENING = "LISTENING"
    THINKING = "THINKING"
    SPEAKING = "SPEAKING"
    OFFLINE = "OFFLINE"
    ERROR = "ERROR"


@dataclass
class SimulatedRobot:
    """In-memory representation of a NOVA ESP32-S3 Robot (simulation only, no AI)."""

    hardware_uid: str
    name: str = "nova-sim-001"
    firmware_version: str = "sim-2.0.0"
    robot_id: str | None = None
    tenant_id: str | None = None
    device_token: str | None = None
    state: RobotState = RobotState.OFFLINE
    volume: int = 65
    brightness: int = 80
    connected: bool = False
    event_log: list[dict[str, Any]] = field(default_factory=list)

    def connect(self) -> dict[str, Any]:
        self.connected = True
        self.state = RobotState.IDLE
        return self._record_event("CONNECTED", {"state": self.state.value})

    def disconnect(self) -> dict[str, Any]:
        self.connected = False
        self.state = RobotState.OFFLINE
        return self._record_event("DISCONNECTED", {"state": self.state.value})

    def set_state(self, new_state: RobotState) -> dict[str, Any]:
        if not self.connected and new_state != RobotState.OFFLINE:
            raise RuntimeError("Cannot transition to active state while offline")
        self.state = new_state
        return self._record_event("STATE_CHANGED", {"state": self.state.value})

    def apply_command(self, payload: dict[str, Any]) -> dict[str, Any]:
        """Handle backend setting/state command and return structured ACK payload."""
        command_id = payload.get("commandId") or str(uuid4())
        action = payload.get("action")
        params = payload.get("parameters") or {}

        if action == "SET_VOLUME":
            vol = int(params.get("volume", self.volume))
            if not 0 <= vol <= 100:
                return self._ack(command_id, "REJECTED", "INVALID_VOLUME", "Volume must be 0..100")
            self.volume = vol
            self._record_event("SETTINGS_UPDATED", {"volume": self.volume})
            return self._ack(command_id, "SUCCESS")

        if action == "SET_BRIGHTNESS":
            bri = int(params.get("brightness", self.brightness))
            if not 0 <= bri <= 100:
                return self._ack(command_id, "REJECTED", "INVALID_BRIGHTNESS", "Brightness must be 0..100")
            self.brightness = bri
            self._record_event("SETTINGS_UPDATED", {"brightness": self.brightness})
            return self._ack(command_id, "SUCCESS")

        if action == "SET_STATE":
            target = params.get("state", "IDLE")
            try:
                self.set_state(RobotState(target))
            except Exception as exc:
                return self._ack(command_id, "REJECTED", "INVALID_STATE", str(exc))
            return self._ack(command_id, "SUCCESS")

        return self._ack(command_id, "REJECTED", "UNSUPPORTED_ACTION", f"Unsupported action: {action}")

    def build_ws_event(self, event_type: str, payload: dict[str, Any]) -> dict[str, Any]:
        """Construct an envelope matching packages/protocol-specs/ws-event.schema.json."""
        tenant_uuid = self.tenant_id or "00000000-0000-4000-8000-000000000000"
        UUID(tenant_uuid)
        return {
            "version": "1.0",
            "eventId": str(uuid4()),
            "eventType": event_type,
            "tenantId": tenant_uuid,
            "occurredAt": datetime.now(timezone.utc).isoformat(),
            "payload": payload,
        }

    def heartbeat_payload(self) -> dict[str, Any]:
        return {
            "type": "HEARTBEAT",
            "robotId": self.robot_id,
            "hardwareUid": self.hardware_uid,
            "state": self.state.value,
            "volume": self.volume,
            "brightness": self.brightness,
            "timestamp": datetime.now(timezone.utc).isoformat(),
        }

    def _ack(
        self,
        command_id: str,
        status: str,
        error_code: str | None = None,
        error_message: str | None = None,
    ) -> dict[str, Any]:
        ack: dict[str, Any] = {
            "version": "1.0",
            "commandId": command_id,
            "deviceId": self.robot_id or self.hardware_uid,
            "status": status,
            "resultingState": {
                "state": self.state.value,
                "volume": self.volume,
                "brightness": self.brightness,
            },
            "acknowledgedAt": datetime.now(timezone.utc).isoformat(),
        }
        if error_code:
            ack["errorCode"] = error_code
        if error_message:
            ack["errorMessage"] = error_message
        return ack

    def _record_event(self, kind: str, detail: dict[str, Any]) -> dict[str, Any]:
        entry = {
            "event": kind,
            "detail": detail,
            "timestamp": datetime.now(timezone.utc).isoformat(),
        }
        self.event_log.append(entry)
        return entry
