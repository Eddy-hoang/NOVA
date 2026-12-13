"""Host-side contract, security, safety, and compiled C tests for NOVA IoT Node Firmware."""

from __future__ import annotations

import json
import os
import re
import shutil
import subprocess
from datetime import datetime
from pathlib import Path

import pytest
from jsonschema import Draft202012Validator, FormatChecker

REPO_ROOT = Path(__file__).resolve().parents[3]
IOT_NODES_ROOT = REPO_ROOT / "firmware" / "iot-nodes"
SCHEMAS_DIR = REPO_ROOT / "packages" / "protocol-specs"

SHARED_H = IOT_NODES_ROOT / "shared" / "nova_iot_mqtt.h"
SHARED_C = IOT_NODES_ROOT / "shared" / "nova_iot_mqtt.c"
SHARED_CMAKE = IOT_NODES_ROOT / "shared" / "CMakeLists.txt"

SMART_LIGHT_CMAKE = IOT_NODES_ROOT / "smart-light" / "CMakeLists.txt"
SMART_LIGHT_MAIN_CMAKE = IOT_NODES_ROOT / "smart-light" / "main" / "CMakeLists.txt"
SMART_LIGHT_MAIN_C = IOT_NODES_ROOT / "smart-light" / "main" / "app_main.c"

ENV_SENSOR_CMAKE = IOT_NODES_ROOT / "env-sensor" / "CMakeLists.txt"
ENV_SENSOR_MAIN_CMAKE = IOT_NODES_ROOT / "env-sensor" / "main" / "CMakeLists.txt"
ENV_SENSOR_MAIN_C = IOT_NODES_ROOT / "env-sensor" / "main" / "app_main.c"

README_MD = IOT_NODES_ROOT / "README.md"

RESERVED_ESP32S3_GPIOS = (
    set(range(26, 33))  # Internal Quad Flash
    | {33, 34, 35, 36, 37}  # Internal Octal PSRAM
    | {43, 44}  # UART0 console
    | {19, 20}  # USB OTG D-/D+
    | {0, 45, 46}  # Strapping pins (BOOT / VDD_SPI / LOG)
)


def _load_schema(filename: str) -> Draft202012Validator:
    schema_path = SCHEMAS_DIR / filename
    assert schema_path.exists(), f"Protocol schema not found: {schema_path}"
    schema = json.loads(schema_path.read_text(encoding="utf-8"))
    checker = FormatChecker()

    @checker.checks("date-time", ValueError)
    def _check_datetime(value: object) -> bool:
        if not isinstance(value, str):
            return True
        parsed = datetime.fromisoformat(value.replace("Z", "+00:00"))
        if parsed.tzinfo is None:
            raise ValueError("date-time must include explicit timezone")
        return True

    return Draft202012Validator(schema, format_checker=checker)


def _firmware_production_files() -> list[Path]:
    return [
        README_MD,
        SHARED_H,
        SHARED_C,
        SHARED_CMAKE,
        SMART_LIGHT_CMAKE,
        SMART_LIGHT_MAIN_CMAKE,
        SMART_LIGHT_MAIN_C,
        ENV_SENSOR_CMAKE,
        ENV_SENSOR_MAIN_CMAKE,
        ENV_SENSOR_MAIN_C,
    ]


def test_required_project_files_and_cmake_wiring() -> None:
    for path in _firmware_production_files():
        assert path.exists(), f"Missing required firmware file: {path}"
        assert path.stat().st_size > 0, f"Empty firmware file: {path}"

    for project_cmake in (SMART_LIGHT_CMAKE, ENV_SENSOR_CMAKE):
        text = project_cmake.read_text(encoding="utf-8")
        assert "EXTRA_COMPONENT_DIRS" in text
        assert "../shared" in text
        assert "project.cmake" in text

    for main_cmake in (SMART_LIGHT_MAIN_CMAKE, ENV_SENSOR_MAIN_CMAKE):
        text = main_cmake.read_text(encoding="utf-8")
        assert "app_main.c" in text
        assert "shared" in text
        assert "nvs_flash" in text


def test_mqtt_topic_conventions_lwt_qos_and_tls() -> None:
    header = SHARED_H.read_text(encoding="utf-8")
    source = SHARED_C.read_text(encoding="utf-8")
    readme = README_MD.read_text(encoding="utf-8")

    # Canonical topic patterns matching docs/03-contracts/websocket-mqtt-protocol.md & Mosquitto ACL
    for channel in ("command", "ack", "state", "telemetry", "lwt"):
        assert f"nova/%s/devices/%s/{channel}" in source, f"Missing topic pattern for {channel}"
        assert f"nova/{{tenantId}}/devices/{{deviceId}}/{channel}" in readme, (
            f"README missing topic documentation for {channel}"
        )

    # LWT offline payload and QoS 1 retained configuration
    assert '#define NOVA_IOT_LWT_PAYLOAD            "{\\"status\\":\\"OFFLINE\\"}"' in header
    assert "mqtt_cfg.session.last_will.topic = ctx->topic_lwt;" in source
    assert "mqtt_cfg.session.last_will.msg = NOVA_IOT_LWT_PAYLOAD;" in source
    assert "mqtt_cfg.session.last_will.qos = 1;" in source
    assert "mqtt_cfg.session.last_will.retain = 1;" in source

    # Subscribe QoS 1, ACK QoS 1 non-retained, State QoS 1 retained, Telemetry QoS 0 non-retained
    assert "esp_mqtt_client_subscribe(ctx->mqtt_client, ctx->topic_command, 1);" in source
    assert "do_publish(ctx, ctx->topic_ack, ack_buf, 1, 0)" in source
    assert "do_publish(ctx, ctx->topic_state, state_ptr, 1, 1)" in source
    assert "do_publish(ctx, ctx->topic_telemetry, buf, 0, 0)" in source

    # TLS verification & NVS credentials loading
    assert "mqtt_cfg.broker.verification.certificate = ctx->config.ca_cert_pem;" in source
    assert "mqtt_cfg.broker.verification.skip_cert_common_name_check = false;" in source
    assert "nvs_open(NOVA_IOT_NVS_NAMESPACE, NVS_READONLY, &handle)" in source
    assert "mqtt_pass" in source and "mqtt_user" in source


def test_zero_hardcoded_secrets_in_firmware_sources() -> None:
    forbidden_patterns = [
        re.compile(r'password\s*=\s*"[^"]{4,}"', re.IGNORECASE),
        re.compile(r'mqtt_pass\s*=\s*"[^"]{4,}"', re.IGNORECASE),
        re.compile(r'wifi_pass\s*=\s*"[^"]{4,}"', re.IGNORECASE),
        re.compile(r"BEGIN\s+(RSA\s+)?PRIVATE\s+KEY"),
        re.compile(r"nova_dev_password|changeme123|supersecret", re.IGNORECASE),
        re.compile(r"mqtts?://[^/\s:@]+:[^/\s@]+@"),  # inline user:pass@broker URI
        re.compile(r"Bearer\s+[A-Za-z0-9._-]{20,}"),
    ]

    for path in _firmware_production_files():
        text = path.read_text(encoding="utf-8")
        for pat in forbidden_patterns:
            match = pat.search(text)
            assert match is None, f"Potential hardcoded secret in {path}: {match.group(0)}"


def test_low_voltage_hardware_safety_and_safe_gpio_defaults() -> None:
    # Strictly forbid any mains AC wiring guidance
    forbidden_mains_patterns = [
        re.compile(r"\b(110|120|220|230|240)\s*V(\s*AC)?\b", re.IGNORECASE),
        re.compile(r"\bVAC\b"),
        re.compile(r"\bTRIAC\b", re.IGNORECASE),
        re.compile(r"\b(live|hot|neutral)\s+wire\b", re.IGNORECASE),
    ]

    for path in _firmware_production_files():
        text = path.read_text(encoding="utf-8")
        for pat in forbidden_mains_patterns:
            match = pat.search(text)
            assert match is None, f"Forbidden mains AC reference in {path}: {match.group(0)}"

    # Explicit low-voltage safety notices must exist in README and both node apps
    for path in (README_MD, SMART_LIGHT_MAIN_C, ENV_SENSOR_MAIN_C):
        text = path.read_text(encoding="utf-8")
        assert "HARDWARE SAFETY NOTICE" in text, f"Missing hardware safety notice in {path}"
        assert "3.3V" in text, f"Missing 3.3V low-voltage specification in {path}"

    # Verify configured GPIO macros do not collide with reserved ESP32-S3 pins.
    for node_src in (SMART_LIGHT_MAIN_C,):
        text = node_src.read_text(encoding="utf-8")
        assert "TBD" in text, f"Expected TBD pin verification notice in {node_src}"
        gpios = [
            int(m.group(2))
            for m in re.finditer(r"#define\s+(NOVA_[A-Z0-9_]+_GPIO)\s+(\d+)\b", text)
        ]
        assert len(gpios) >= 1
        assert len(gpios) == len(set(gpios)), f"Duplicate GPIO default in {node_src}"
        for gpio in gpios:
            assert gpio not in RESERVED_ESP32S3_GPIOS, (
                f"Unsafe reserved ESP32-S3 GPIO{gpio} in {node_src}"
            )


def test_smart_light_and_env_sensor_node_capabilities() -> None:
    light_src = SMART_LIGHT_MAIN_C.read_text(encoding="utf-8")
    for token in ("TURN_ON", "TURN_OFF", "SET_BRIGHTNESS", "SYNC_STATE", "ledc_set_duty", "nova_iot_config_load_nvs"):
        assert token in light_src, f"smart-light missing expected symbol/action: {token}"

    sensor_src = ENV_SENSOR_MAIN_C.read_text(encoding="utf-8")
    for token in (
        "BME280",
        "DHT22",
        "SYNC_STATE",
        "UNSUPPORTED_FOR_SENSOR",
        "nova_iot_config_load_nvs",
    ):
        assert token in sensor_src, f"env-sensor missing expected symbol: {token}"
    assert r'\"sensorReady\":false' in sensor_src
    for token in ("nova_iot_mqtt_publish_telemetry", "temperatureC", "humidityPct", "i2c_new_master_bus"):
        assert token not in sensor_src


def test_command_schema_conformance_reference_payloads() -> None:
    cmd_validator = _load_schema("mqtt-command.schema.json")
    valid_commands = [
        {
            "version": "1.0",
            "commandId": "11111111-1111-4111-8111-111111111111",
            "deviceId": "22222222-2222-4222-8222-222222222222",
            "action": "TURN_ON",
            "parameters": {},
            "issuedAt": "2026-12-10T18:00:00Z",
            "ttlSeconds": 15,
        },
        {
            "version": "1.0",
            "commandId": "11111111-1111-4111-8111-111111111112",
            "correlationId": "55555555-5555-4555-8555-555555555555",
            "deviceId": "22222222-2222-4222-8222-222222222222",
            "action": "SET_BRIGHTNESS",
            "parameters": {"brightness": 65},
            "issuedAt": "2026-12-10T18:00:00Z",
            "ttlSeconds": 30,
        },
        {
            "version": "1.0",
            "commandId": "11111111-1111-4111-8111-111111111113",
            "deviceId": "33333333-3333-4333-8333-333333333333",
            "action": "SYNC_STATE",
            "issuedAt": "2026-12-10T18:00:00Z",
        },
    ]
    for payload in valid_commands:
        errors = list(cmd_validator.iter_errors(payload))
        assert not errors, f"Command payload failed schema validation: {errors}"


def test_compiled_c_mqtt_helper_idempotency_expiration_and_schemas(tmp_path: Path) -> None:
    gcc = Path(r"C:\MinGW\bin\gcc.exe")
    if not gcc.exists():
        found = shutil.which("gcc")
        assert found is not None, "GCC compiler not found for native C verification"
        gcc = Path(found)

    tests_dir = IOT_NODES_ROOT / "tests"
    stub_dir = tests_dir / "host_stubs"
    runner_c = tests_dir / "c_iot_test_runner.c"
    exe_name = "c_iot_test_runner.exe" if os.name == "nt" else "c_iot_test_runner"
    out_exe = tmp_path / exe_name

    compile_cmd = [
        str(gcc),
        "-Wall",
        "-Wextra",
        "-Werror",
        "-std=gnu11",
        "-O2",
        "-DNOVA_IOT_HOST_TEST",
        f"-I{stub_dir}",
        f"-I{IOT_NODES_ROOT / 'shared'}",
        str(runner_c),
        str(SHARED_C),
        "-lm",
        "-o",
        str(out_exe),
    ]
    comp = subprocess.run(compile_cmd, capture_output=True, text=True, check=False)
    assert comp.returncode == 0, f"GCC compile failed:\nSTDOUT:\n{comp.stdout}\nSTDERR:\n{comp.stderr}"

    run = subprocess.run([str(out_exe)], capture_output=True, text=True, check=False)
    assert run.returncode == 0, f"C test runner failed:\nSTDOUT:\n{run.stdout}\nSTDERR:\n{run.stderr}"
    assert "SUMMARY ok=1" in run.stdout

    ack_validator = _load_schema("mqtt-ack.schema.json")
    telemetry_validator = _load_schema("mqtt-telemetry.schema.json")

    ack_payloads: list[dict] = []
    telemetry_payloads: list[dict] = []
    state_payloads: list[dict] = []

    for line in run.stdout.splitlines():
        if not line.startswith("PUB "):
            continue
        topic, qos_str, retain_str, payload_str = line[4:].split("|", 3)
        qos = int(qos_str)
        retain = int(retain_str)
        payload = json.loads(payload_str)

        if topic.endswith("/ack"):
            assert qos == 1 and retain == 0, f"ACK must be QoS 1 retain=0, got qos={qos} retain={retain}"
            errors = list(ack_validator.iter_errors(payload))
            assert not errors, f"C-generated ACK failed mqtt-ack.schema.json: {errors}\nPayload: {payload}"
            ack_payloads.append(payload)
        elif topic.endswith("/telemetry"):
            assert qos == 0 and retain == 0, f"Telemetry must be QoS 0 retain=0, got qos={qos} retain={retain}"
            errors = list(telemetry_validator.iter_errors(payload))
            assert not errors, (
                f"C-generated Telemetry failed mqtt-telemetry.schema.json: {errors}\nPayload: {payload}"
            )
            telemetry_payloads.append(payload)
        elif topic.endswith("/state"):
            assert qos == 1 and retain == 1, f"State must be QoS 1 retain=1, got qos={qos} retain={retain}"
            state_payloads.append(payload)
        else:
            pytest.fail(f"Unexpected MQTT topic emitted by C helper: {topic}")

    # Verify full coverage of ACK statuses (SUCCESS, REJECTED, ERROR), idempotency, expiration, and telemetry
    ack_statuses = {p["status"] for p in ack_payloads}
    assert ack_statuses == {"SUCCESS", "REJECTED", "ERROR"}, f"Expected all ACK statuses, got {ack_statuses}"

    error_codes = {p.get("errorCode") for p in ack_payloads if "errorCode" in p}
    assert "COMMAND_EXPIRED" in error_codes
    assert "INVALID_BRIGHTNESS" in error_codes
    assert "PWM_HARDWARE_ERROR" in error_codes
    assert "UNSUPPORTED_FOR_SENSOR" in error_codes
    assert "INVALID_PAYLOAD" in error_codes

    # Duplicate TURN_ON commandId must appear twice with identical payloads (cached idempotent ACK)
    dup_acks = [p for p in ack_payloads if p["commandId"] == "11111111-1111-4111-8111-111111111111"]
    assert len(dup_acks) == 2 and dup_acks[0] == dup_acks[1]

    # Both smart-light and env-sensor telemetry payloads validated
    assert len(telemetry_payloads) == 2
    assert telemetry_payloads[0]["metrics"] == {"power": "ON", "brightness": 45}
    assert telemetry_payloads[1]["metrics"]["temperatureC"] == pytest.approx(26.4)
    assert telemetry_payloads[1]["metrics"]["humidityPct"] == pytest.approx(61.5)
    assert len(state_payloads) >= 3
