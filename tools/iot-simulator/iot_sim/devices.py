"""Simulated IoT devices (Smart Light, Temperature Sensor, Humidity Sensor) with idempotency & TTL."""

from __future__ import annotations

from collections import OrderedDict
from dataclasses import dataclass, field
from datetime import datetime, timezone
from enum import Enum
from typing import Any
from uuid import UUID


class DeviceKind(str, Enum):
    LIGHT = "LIGHT"
    TEMPERATURE_SENSOR = "TEMPERATURE_SENSOR"
    HUMIDITY_SENSOR = "HUMIDITY_SENSOR"


@dataclass
class SimulatedIotDevice:
    """Simulated IoT node adhering to NOVA MQTT JSON Schemas."""

    tenant_id: str
    device_id: str
    device_code: str
    kind: DeviceKind = DeviceKind.LIGHT
    power: str = "OFF"
    brightness: int = 80
    temperature_c: float = 26.5
    humidity_pct: float = 62.0
    online: bool = True
    seen_commands: OrderedDict[str, dict[str, Any]] = field(default_factory=OrderedDict)
    max_idempotency_cache: int = 256

    def topic(self, channel: str) -> str:
        return f"nova/{self.tenant_id}/devices/{self.device_id}/{channel}"

    def build_state_payload(self) -> dict[str, Any]:
        if self.kind == DeviceKind.LIGHT:
            return {"connectivity": "ONLINE" if self.online else "OFFLINE", "power": self.power, "brightness": self.brightness}
        if self.kind == DeviceKind.TEMPERATURE_SENSOR:
            return {"connectivity": "ONLINE" if self.online else "OFFLINE", "temperatureC": self.temperature_c}
        return {"connectivity": "ONLINE" if self.online else "OFFLINE", "humidityPct": self.humidity_pct}

    def build_lwt_payload(self) -> dict[str, Any]:
        return {
            "connectivity": "OFFLINE",
            "reason": "LWT_UNEXPECTED_DISCONNECT",
            "deviceId": self.device_id,
            "timestamp": datetime.now(timezone.utc).isoformat(),
        }

    def build_telemetry_payload(self, deterministic_step: int = 0) -> dict[str, Any]:
        """Build payload conforming to packages/protocol-specs/mqtt-telemetry.schema.json."""
        if self.kind == DeviceKind.TEMPERATURE_SENSOR:
            metrics: dict[str, Any] = {"temperatureC": round(self.temperature_c + (deterministic_step % 3) * 0.2, 2)}
        elif self.kind == DeviceKind.HUMIDITY_SENSOR:
            metrics = {"humidityPct": round(self.humidity_pct + (deterministic_step % 3) * 0.5, 2)}
        else:
            metrics = {"power": self.power, "brightness": self.brightness}

        return {
            "version": "1.0",
            "deviceId": self.device_id,
            "rssiDbm": -56,
            "uptimeSeconds": 60 + deterministic_step * 10,
            "metrics": metrics,
            "recordedAt": datetime.now(timezone.utc).isoformat(),
        }

    def handle_command(self, raw_payload: dict[str, Any], now: datetime | None = None) -> dict[str, Any]:
        """Validate, deduplicate, check TTL, execute command, and return ACK matching mqtt-ack.schema.json."""
        current_time = now or datetime.now(timezone.utc)
        if not isinstance(raw_payload, dict):
            return self._build_ack("00000000-0000-4000-8000-000000000000", "REJECTED", "INVALID_PAYLOAD", "Command must be an object.", current_time)
        command_id = raw_payload.get("commandId")
        try:
            if not isinstance(command_id, str):
                raise ValueError("UUID string required")
            UUID(command_id)
        except ValueError:
            return self._build_ack("00000000-0000-4000-8000-000000000000", "REJECTED", "INVALID_PAYLOAD", "commandId must be a UUID.", current_time)
        target_device = raw_payload.get("deviceId")
        version = raw_payload.get("version")
        action = raw_payload.get("action")
        issued_at_raw = raw_payload.get("issuedAt")

        # 1. Basic structural & identity validation
        if version != "1.0" or not command_id or target_device != self.device_id or not issued_at_raw:
            return self._build_ack(
                command_id or "00000000-0000-4000-8000-000000000000",
                "REJECTED",
                "INVALID_PAYLOAD",
                "Missing or mismatched version, commandId, deviceId, or issuedAt.",
                current_time,
            )

        # 2. Idempotency check: return cached ACK without re-executing side effects
        if command_id in self.seen_commands:
            return self.seen_commands[command_id]

        # 3. Expiration (TTL) check
        try:
            issued_at = datetime.fromisoformat(issued_at_raw.replace("Z", "+00:00"))
            if issued_at.tzinfo is None:
                raise ValueError("Timezone required")
        except (ValueError, AttributeError, TypeError):
            return self._build_ack(command_id, "REJECTED", "INVALID_TIMESTAMP", "Invalid issuedAt ISO-8601 timestamp.", current_time)

        ttl = raw_payload.get("ttlSeconds", 15)
        params = raw_payload.get("parameters", {})
        if type(ttl) is not int or not 1 <= ttl <= 300 or not isinstance(params, dict) or not isinstance(action, str):
            return self._build_ack(command_id, "REJECTED", "INVALID_PAYLOAD", "Invalid TTL, parameters, or action.", current_time)
        if (current_time - issued_at).total_seconds() > ttl:
            ack = self._build_ack(command_id, "REJECTED", "COMMAND_EXPIRED", "Command exceeded ttlSeconds window.", current_time)
            self._cache_ack(command_id, ack)
            return ack

        # 4. Execute allowed action
        if self.kind != DeviceKind.LIGHT and action in {"TURN_ON", "TURN_OFF", "SET_BRIGHTNESS"}:
            ack = self._build_ack(command_id, "REJECTED", "UNSUPPORTED_FOR_SENSOR", f"Action {action} not supported on {self.kind.value}.", current_time)
            self._cache_ack(command_id, ack)
            return ack

        if action == "TURN_ON":
            self.power = "ON"
        elif action == "TURN_OFF":
            self.power = "OFF"
        elif action == "SET_BRIGHTNESS":
            bri = params.get("brightness", -1)
            if type(bri) is not int or not 0 <= bri <= 100:
                ack = self._build_ack(command_id, "REJECTED", "INVALID_BRIGHTNESS", "Brightness must be 0..100.", current_time)
                self._cache_ack(command_id, ack)
                return ack
            self.brightness = bri
            self.power = "ON" if bri > 0 else "OFF"
        elif action == "SYNC_STATE":
            pass
        else:
            ack = self._build_ack(command_id, "REJECTED", "UNSUPPORTED_ACTION", f"Unsupported action: {action}", current_time)
            self._cache_ack(command_id, ack)
            return ack

        ack = self._build_ack(command_id, "SUCCESS", None, None, current_time)
        self._cache_ack(command_id, ack)
        return ack

    def _cache_ack(self, command_id: str, ack: dict[str, Any]) -> None:
        self.seen_commands[command_id] = ack
        if len(self.seen_commands) > self.max_idempotency_cache:
            self.seen_commands.popitem(last=False)

    def _build_ack(
        self,
        command_id: str,
        status: str,
        error_code: str | None,
        error_message: str | None,
        timestamp: datetime,
    ) -> dict[str, Any]:
        ack: dict[str, Any] = {
            "version": "1.0",
            "commandId": command_id,
            "deviceId": self.device_id,
            "status": status,
            "resultingState": self.build_state_payload(),
            "acknowledgedAt": timestamp.isoformat(),
        }
        if error_code:
            ack["errorCode"] = error_code
        if error_message:
            ack["errorMessage"] = error_message
        return ack
