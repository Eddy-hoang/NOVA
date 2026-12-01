"""Live M2.1 verification for PostgreSQL schemas/roles and Mosquitto auth/2-way ACL."""

from __future__ import annotations

import subprocess
import time
from pathlib import Path

import paho.mqtt.client as mqtt

ROOT = Path(__file__).resolve().parent.parent
ENV = dict(
    line.split("=", 1)
    for line in (ROOT / ".env").read_text(encoding="utf-8").splitlines()
    if "=" in line and not line.startswith("#")
)


def psql(user: str, pw: str, sql: str) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        [
            "docker",
            "exec",
            "-e",
            f"PGPASSWORD={pw}",
            "nova-postgres",
            "psql",
            "-U",
            user,
            "-d",
            ENV["POSTGRES_DB"],
            "-tAc",
            sql,
        ],
        capture_output=True,
        text=True,
    )


def main() -> None:
    ext = psql(
        ENV["POSTGRES_ADMIN_USER"],
        ENV["POSTGRES_ADMIN_PASSWORD"],
        "SELECT extname FROM pg_extension WHERE extname='vector';",
    )
    schemas = psql(
        ENV["POSTGRES_ADMIN_USER"],
        ENV["POSTGRES_ADMIN_PASSWORD"],
        "SELECT schema_name FROM information_schema.schemata WHERE schema_name IN ('core','ai') ORDER BY 1;",
    )
    roles = psql(
        ENV["POSTGRES_ADMIN_USER"],
        ENV["POSTGRES_ADMIN_PASSWORD"],
        "SELECT rolname || ':super=' || rolsuper FROM pg_roles WHERE rolname LIKE 'nova_%' ORDER BY 1;",
    )
    print("1. pgvector:", ext.stdout.strip(), "| schemas:", schemas.stdout.splitlines())
    print("2. roles:", roles.stdout.splitlines())
    assert ext.stdout.strip() == "vector"
    assert schemas.stdout.splitlines() == ["ai", "core"]

    r_core_ai = psql(
        ENV["NOVA_CORE_APP_USER"], ENV["NOVA_CORE_APP_PASSWORD"], "CREATE TABLE ai.bad(id int);"
    )
    r_ai_core = psql(
        ENV["NOVA_AI_APP_USER"], ENV["NOVA_AI_APP_PASSWORD"], "CREATE TABLE core.bad(id int);"
    )
    print("3. core_app -> ai DENIED rc:", r_core_ai.returncode, "| ai_app -> core DENIED rc:", r_ai_core.returncode)
    assert r_core_ai.returncode != 0 and r_ai_core.returncode != 0

    received: list[str] = []
    be = mqtt.Client(callback_api_version=mqtt.CallbackAPIVersion.VERSION2, client_id="verify-be")
    be.username_pw_set(ENV["MQTT_BACKEND_USERNAME"], ENV["MQTT_BACKEND_PASSWORD"])
    be.on_message = lambda _c, _u, m: received.append(m.topic)
    be.connect("127.0.0.1", 1883, 30)
    be.subscribe("nova/#", qos=1)
    be.loop_start()
    time.sleep(0.3)

    dev = mqtt.Client(callback_api_version=mqtt.CallbackAPIVersion.VERSION2, client_id="verify-dev")
    dev.username_pw_set("22222222-2222-4222-8222-222222222222", ENV["MQTT_SIM_DEVICE_PASSWORD"])
    dev.connect("127.0.0.1", 1883, 30)
    dev.loop_start()
    allowed_topic = "nova/44444444-4444-4444-8444-444444444444/devices/22222222-2222-4222-8222-222222222222/telemetry"
    denied_topic = "nova/99999999-9999-4999-8999-999999999999/devices/22222222-2222-4222-8222-222222222222/telemetry"
    dev.publish(allowed_topic, "{}", qos=1).wait_for_publish(timeout=3)
    dev.publish(denied_topic, "{}", qos=1)
    time.sleep(0.6)
    dev.loop_stop()
    dev.disconnect()
    be.loop_stop()
    be.disconnect()
    print("4. MQTT 2-way ACL received (expect ONLY tenant 4444...):", received)
    assert received == [allowed_topic], f"Expected only allowed topic, got {received}"

    anon_reason: list[str] = []
    anon = mqtt.Client(callback_api_version=mqtt.CallbackAPIVersion.VERSION2, client_id="verify-anon")
    anon.on_connect = lambda _c, _u, _f, reason, _p: anon_reason.append(str(reason))
    anon.connect("127.0.0.1", 1883, 30)
    anon.loop_start()
    time.sleep(0.5)
    anon.loop_stop()
    anon.disconnect()
    print("5. MQTT anon connect reason:", anon_reason)
    assert anon_reason and "Not authorized" in anon_reason[0]

    print("ALL M2.1 INFRASTRUCTURE SECURITY CHECKS PASSED.")


if __name__ == "__main__":
    main()
