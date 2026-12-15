"""NOVA AIoT <-> ESP32-WROOM-32 HTTP-to-MQTT Bridge.

Connects to local Mosquitto (127.0.0.1:1883) using backend credentials from .env
and translates NOVA IoT MQTT commands for Lamp (GPIO 27) and Fan (GPIO 26) into
HTTP GET requests against the ESP32's existing WebServer (/lamp/on, /lamp/off,
/fan/on, /fan/off, /status).
"""

from __future__ import annotations

import argparse
import json
import signal
import sys
import threading
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import paho.mqtt.client as mqtt

DEFAULT_TENANT_ID = "460a73d8-87ea-40d3-9791-ccae1f919805"
DEFAULT_LAMP_ID = "a1000001-0000-4000-8000-000000000001"
DEFAULT_FAN_ID = "a1000002-0000-4000-8000-000000000002"


def load_dotenv(env_path: Path) -> dict[str, str]:
    values: dict[str, str] = {}
    if not env_path.exists():
        return values
    for raw_line in env_path.read_text(encoding="utf-8").splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, val = line.split("=", 1)
        key = key.strip()
        val = val.strip().strip('"').strip("'")
        values[key] = val
    return values


def normalize_base_url(esp_ip: str) -> str:
    cleaned = esp_ip.strip().rstrip("/")
    if not cleaned.startswith(("http://", "https://")):
        return f"http://{cleaned}"
    return cleaned


def http_get_text(url: str, timeout: float = 3.0) -> str:
    req = urllib.request.Request(url, method="GET")
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return resp.read().decode("utf-8", errors="replace")


def make_mqtt_client(client_id: str) -> mqtt.Client:
    if hasattr(mqtt, "CallbackAPIVersion"):
        return mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id=client_id)
    return mqtt.Client(client_id=client_id)


class EspHttpBridge:
    def __init__(
        self,
        esp_base_url: str,
        broker_host: str,
        broker_port: int,
        username: str,
        password: str,
        tenant_id: str,
        lamp_id: str,
        fan_id: str,
    ) -> None:
        self.esp_base_url = esp_base_url
        self.broker_host = broker_host
        self.broker_port = broker_port
        self.tenant_id = tenant_id
        self.lamp_id = lamp_id
        self.fan_id = fan_id

        self.device_kind_by_id = {
            lamp_id: "lamp",
            fan_id: "fan",
        }
        self.last_power = {
            lamp_id: "OFF",
            fan_id: "OFF",
        }
        self._stop_event = threading.Event()
        self._client = make_mqtt_client(f"nova-esp-bridge-{int(time.time())}")
        if username:
            self._client.username_pw_set(username, password)
        self._client.on_connect = self._on_connect
        self._client.on_message = self._on_message

    def topic(self, device_id: str, channel: str) -> str:
        return f"nova/{self.tenant_id}/devices/{device_id}/{channel}"

    def _on_connect(self, client: mqtt.Client, _userdata: Any, _flags: Any, rc: Any, _props: Any = None) -> None:
        rc_val = getattr(rc, "value", rc)
        if rc_val != 0:
            print(f"[BRIDGE] MQTT connect failed rc={rc}", flush=True)
            return
        print(f"[BRIDGE] Connected to MQTT {self.broker_host}:{self.broker_port}", flush=True)
        for dev_id in (self.lamp_id, self.fan_id):
            cmd_topic = self.topic(dev_id, "command")
            client.subscribe(cmd_topic, qos=1)
            print(f"[BRIDGE] Subscribed: {cmd_topic}", flush=True)

    def _on_message(self, _client: mqtt.Client, _userdata: Any, msg: mqtt.MQTTMessage) -> None:
        parts = msg.topic.split("/")
        if len(parts) != 5 or parts[0] != "nova" or parts[4] != "command":
            return
        device_id = parts[3]
        kind = self.device_kind_by_id.get(device_id)
        if not kind:
            return

        try:
            cmd = json.loads(msg.payload.decode("utf-8"))
        except Exception as exc:
            print(f"[BRIDGE] Invalid JSON command: {exc}", flush=True)
            return

        command_id = str(cmd.get("commandId", ""))
        action = str(cmd.get("action", "")).upper()
        params = cmd.get("parameters") or {}
        target_power = self._resolve_target_power(device_id, action, params)

        if target_power is None:
            self._publish_ack(
                device_id,
                command_id,
                "FAILED",
                resulting_state={"power": self.last_power[device_id]},
                error_code="UNSUPPORTED_ACTION",
            )
            return

        endpoint = f"{self.esp_base_url}/{kind}/{'on' if target_power == 'ON' else 'off'}"
        try:
            reply = http_get_text(endpoint, timeout=3.5)
            self.last_power[device_id] = target_power
            print(f"[BRIDGE] {kind.upper()} -> {target_power} ({endpoint}) => {reply.strip()}", flush=True)
            self._publish_state(device_id, target_power)
            self._publish_ack(
                device_id,
                command_id,
                "SUCCESS",
                resulting_state={"power": target_power},
            )
        except Exception as exc:
            print(f"[BRIDGE] HTTP error calling {endpoint}: {exc}", flush=True)
            self._publish_ack(
                device_id,
                command_id,
                "FAILED",
                resulting_state={"power": self.last_power[device_id]},
                error_code="ESP_UNREACHABLE",
            )

    def _resolve_target_power(self, device_id: str, action: str, params: dict[str, Any]) -> str | None:
        if action in ("TURN_ON", "ON"):
            return "ON"
        if action in ("TURN_OFF", "OFF"):
            return "OFF"
        if action == "TOGGLE":
            return "OFF" if self.last_power.get(device_id) == "ON" else "ON"
        if action == "SET_POWER":
            val = params.get("power")
            if isinstance(val, bool):
                return "ON" if val else "OFF"
            if isinstance(val, str) and val.upper() in ("ON", "OFF"):
                return val.upper()
        return None

    def _publish_state(self, device_id: str, power: str) -> None:
        payload = json.dumps({"power": power})
        self._client.publish(self.topic(device_id, "state"), payload, qos=1, retain=False)

    def _publish_ack(
        self,
        device_id: str,
        command_id: str,
        status: str,
        resulting_state: dict[str, Any],
        error_code: str | None = None,
    ) -> None:
        ack: dict[str, Any] = {
            "version": "1.0",
            "commandId": command_id,
            "deviceId": device_id,
            "status": status,
            "resultingState": resulting_state,
            "executedAt": datetime.now(timezone.utc).isoformat(),
        }
        if error_code:
            ack["errorCode"] = error_code
        self._client.publish(self.topic(device_id, "ack"), json.dumps(ack), qos=1, retain=False)

    def sync_status_once(self) -> None:
        status_url = f"{self.esp_base_url}/status"
        try:
            raw = http_get_text(status_url, timeout=2.5)
            data = json.loads(raw)
            lamp_power = "ON" if data.get("lamp") else "OFF"
            fan_power = "ON" if data.get("fan") else "OFF"
            self.last_power[self.lamp_id] = lamp_power
            self.last_power[self.fan_id] = fan_power
            self._publish_state(self.lamp_id, lamp_power)
            self._publish_state(self.fan_id, fan_power)
            print(f"[BRIDGE] ESP32 ONLINE ({status_url}) -> lamp={lamp_power}, fan={fan_power}", flush=True)
        except Exception as exc:
            print(f"[BRIDGE] Waiting for ESP32 at {status_url} ({exc})", flush=True)
            for dev_id in (self.lamp_id, self.fan_id):
                self._client.publish(self.topic(dev_id, "lwt"), "OFFLINE", qos=1, retain=False)

    def run(self) -> None:
        self._client.connect(self.broker_host, self.broker_port, keepalive=30)
        self._client.loop_start()
        try:
            while not self._stop_event.is_set():
                self.sync_status_once()
                self._stop_event.wait(10.0)
        finally:
            for dev_id in (self.lamp_id, self.fan_id):
                self._client.publish(self.topic(dev_id, "lwt"), "OFFLINE", qos=1, retain=False)
            self._client.loop_stop()
            self._client.disconnect()

    def stop(self) -> None:
        self._stop_event.set()


def main() -> int:
    root = Path(__file__).resolve().parent.parent
    dotenv = load_dotenv(root / ".env")

    parser = argparse.ArgumentParser(description="Bridge NOVA MQTT commands to ESP32 HTTP WebServer")
    parser.add_argument("--esp-ip", required=True, help="ESP32 IP address or URL (e.g. 192.168.137.50)")
    parser.add_argument("--broker-host", default="127.0.0.1")
    parser.add_argument("--broker-port", type=int, default=int(dotenv.get("MQTT_BROKER_PORT", "1883")))
    parser.add_argument("--username", default=dotenv.get("MQTT_BACKEND_USERNAME", "nova_backend_svc"))
    parser.add_argument("--password", default=dotenv.get("MQTT_BACKEND_PASSWORD", ""))
    parser.add_argument("--tenant-id", default=DEFAULT_TENANT_ID)
    parser.add_argument("--lamp-id", default=DEFAULT_LAMP_ID)
    parser.add_argument("--fan-id", default=DEFAULT_FAN_ID)
    args = parser.parse_args()

    bridge = EspHttpBridge(
        esp_base_url=normalize_base_url(args.esp_ip),
        broker_host=args.broker_host,
        broker_port=args.broker_port,
        username=args.username,
        password=args.password,
        tenant_id=args.tenant_id,
        lamp_id=args.lamp_id,
        fan_id=args.fan_id,
    )

    def _sig_handler(_signum: int, _frame: Any) -> None:
        print("\n[BRIDGE] Stopping...", flush=True)
        bridge.stop()

    signal.signal(signal.SIGINT, _sig_handler)
    signal.signal(signal.SIGTERM, _sig_handler)
    bridge.run()
    return 0


if __name__ == "__main__":
    sys.exit(main())
