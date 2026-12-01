"""MQTT client wrapper for NOVA IoT Simulator (QoS 1 command/ack, LWT, telemetry)."""

from __future__ import annotations

import json
import time
from typing import Any

import paho.mqtt.client as mqtt

from .devices import SimulatedIotDevice


def create_mqtt_client(
    device: SimulatedIotDevice,
    username: str,
    password: str,
    drop_ack: bool = False,
) -> mqtt.Client:
    """Create a configured paho-mqtt v2 client with LWT and command subscription."""
    client = mqtt.Client(
        callback_api_version=mqtt.CallbackAPIVersion.VERSION2,
        client_id=f"iot-sim-{device.device_code}",
        protocol=mqtt.MQTTv311,
    )
    client.username_pw_set(username=username, password=password)
    client.will_set(
        topic=device.topic("lwt"),
        payload=json.dumps(device.build_lwt_payload()),
        qos=1,
        retain=True,
    )
    client.reconnect_delay_set(min_delay=1, max_delay=16)

    def on_connect(c: mqtt.Client, _userdata: Any, _flags: Any, reason_code: Any, _props: Any) -> None:
        if reason_code == 0:
            device.online = True
            c.subscribe(device.topic("command"), qos=1)
            c.publish(device.topic("state"), json.dumps(device.build_state_payload()), qos=1, retain=True)
            print(f"[CONNECTED] {device.device_code} ({device.kind.value}) -> {device.topic('command')}")
        else:
            print(f"[CONNECT_FAILED] reason={reason_code}")

    def on_message(c: mqtt.Client, _userdata: Any, msg: mqtt.MQTTMessage) -> None:
        try:
            payload = json.loads(msg.payload.decode("utf-8"))
        except Exception:
            print("[ERROR] Received invalid JSON command payload")
            return

        ack = device.handle_command(payload)
        if drop_ack:
            print(f"[SIM_DROP_ACK] Skipping ACK for commandId={ack['commandId']} (timeout test)")
            return

        c.publish(device.topic("ack"), json.dumps(ack), qos=1, retain=False)
        c.publish(device.topic("state"), json.dumps(device.build_state_payload()), qos=1, retain=True)
        print(f"[ACK] commandId={ack['commandId']} status={ack['status']} state={device.build_state_payload()}")

    client.on_connect = on_connect
    client.on_message = on_message
    return client


def run_mqtt_loop(
    device: SimulatedIotDevice,
    broker_host: str,
    broker_port: int,
    username: str,
    password: str,
    telemetry_interval_s: float = 10.0,
    deterministic_cycles: int | None = None,
    drop_ack: bool = False,
) -> None:
    client = create_mqtt_client(device, username=username, password=password, drop_ack=drop_ack)
    client.connect(broker_host, broker_port, keepalive=30)
    client.loop_start()
    try:
        step = 0
        while deterministic_cycles is None or step < deterministic_cycles:
            telemetry = device.build_telemetry_payload(deterministic_step=step)
            client.publish(device.topic("telemetry"), json.dumps(telemetry), qos=0, retain=False)
            print(f"[TELEMETRY] {device.device_code}: {telemetry['metrics']}")
            step += 1
            if deterministic_cycles is not None and step >= deterministic_cycles:
                break
            time.sleep(telemetry_interval_s)
    finally:
        client.loop_stop()
        client.disconnect()
