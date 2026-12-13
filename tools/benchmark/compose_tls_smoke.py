"""Exercise the built production images in a disposable, loopback-only Compose project."""

import argparse
import base64
import hashlib
import http.client
import json
import os
from pathlib import Path
import secrets
import ssl
import statistics
import subprocess
import sys
import tempfile
import time
from urllib.parse import urlencode

from websockets.sync.client import connect

ROOT = Path(__file__).resolve().parents[2]
COMPOSE = ROOT / "infrastructure/docker-compose.prod.yml"
sys.path.insert(0, str(ROOT / "tools/robot-simulator"))

from robot_sim.state import SimulatedRobot


def verify_robot_round_trip(request, ws_base, context, token):
    auth = {"Authorization": f"Bearer {token}"}
    json_headers = {"Content-Type": "application/json"}

    def api(method, path, expected, body=None, headers=auth):
        payload = None if body is None else json.dumps(body)
        status, response = request(method, "/api/v1" + path, payload,
                                   headers | (json_headers if body is not None else {}))
        if status != expected:
            raise RuntimeError(f"{method} {path} returned {status}, expected {expected}")
        return json.loads(response)

    simulator = SimulatedRobot(hardware_uid="nova-compose-smoke", name="NOVA Smoke Robot")
    pairing = api("POST", "/robots/pairing-tokens", 201)
    provisioned = api("POST", "/robots/provision", 200, {
        "hardwareUid": simulator.hardware_uid, "pairingCode": pairing["pairingCode"],
        "firmwareVersion": simulator.firmware_version, "name": simulator.name,
    }, headers={})
    robot_id = provisioned["robotId"]
    simulator.robot_id = robot_id
    simulator.tenant_id = provisioned["tenantId"]
    simulator.device_token = provisioned["deviceToken"]
    robot_path = f"/robots/{robot_id}"

    def wait_state(predicate, description):
        deadline = time.monotonic() + 10
        while time.monotonic() < deadline:
            if predicate():
                return
            time.sleep(0.2)
        raise RuntimeError(f"Timed out waiting for {description}")

    client_url = ws_base + "/ws/client?" + urlencode({"token": token})
    with connect(client_url, ssl=context) as client:
        # A pong confirms the client session is ready before the robot connects.
        if not client.ping().wait(5):
            raise RuntimeError("Client WebSocket did not respond to ping")
        with connect(ws_base + "/ws/robot", ssl=context, additional_headers={
            "X-Device-Token": simulator.device_token,
        }) as robot:
            simulator.connect()
            wait_state(lambda: api("GET", robot_path, 200)["status"] == "ONLINE", "robot online")
            robot.send(json.dumps(simulator.heartbeat_payload() | {"state": "HAPPY"}))
            deadline = time.monotonic() + 10
            while True:
                event = json.loads(client.recv(timeout=max(0, deadline - time.monotonic())))
                payload = event.get("payload", {})
                if (event.get("eventType") == "ROBOT_EMOTION_CHANGED"
                        and payload.get("robotId") == robot_id and payload.get("state") == "HAPPY"):
                    break
            if api("GET", robot_path, 200)["emotionState"] != "HAPPY":
                raise RuntimeError("Updated robot state unavailable after the client event")
            api("PATCH", robot_path + "/settings", 200, {"volume": 75})
            command = json.loads(robot.recv(timeout=10))
            if command.get("action") != "SET_VOLUME":
                raise RuntimeError("Unexpected robot command")
            ack = simulator.apply_command(command)
            if ack["status"] != "SUCCESS" or simulator.volume != 75:
                raise RuntimeError("Robot simulator could not apply the volume command")
            robot.send(json.dumps(ack))

            def ack_saved():
                for event in api("GET", robot_path + "/events", 200)["items"]:
                    if event["eventType"] == "ROBOT_COMMAND_ACK":
                        payload = json.loads(event["payload"])
                        if payload.get("commandId") == command["commandId"] and payload.get("status") == "SUCCESS":
                            return True
                return False

            wait_state(ack_saved, "persisted robot ACK")
    wait_state(lambda: api("GET", robot_path, 200)["status"] == "OFFLINE", "robot offline")
    print("Robot pairing, WSS heartbeat, committed client event, volume ACK and disconnect verified")


def smoke(directory, openssl, keytool):
    project = "nova-smoke-" + secrets.token_hex(4)
    env = os.environ.copy()
    for key in ("POSTGRES_ADMIN_PASSWORD", "NOVA_CORE_APP_PASSWORD", "NOVA_CORE_MIGRATOR_PASSWORD",
                "NOVA_AI_APP_PASSWORD", "NOVA_AI_MIGRATOR_PASSWORD", "MQTT_BACKEND_PASSWORD"):
        env[key] = secrets.token_hex(24)
    for key in ("INTERNAL_SERVICE_JWT_SECRET", "JWT_SECRET_BASE64"):
        env[key] = base64.b64encode(secrets.token_bytes(32)).decode()
    for key, role in (("AI_DATABASE_URL", "app"), ("AI_MIGRATOR_DATABASE_URL", "migrator")):
        password = env[f"NOVA_AI_{role.upper()}_PASSWORD"]
        env[key] = f"postgresql://nova_ai_{role}:{password}@postgres:5432/nova_smoke"
    # Mount only the disposable certificate pair into the proxy and broker.
    cert_dir = directory / "certs"
    cert_dir.mkdir()
    env.update(POSTGRES_DB="nova_smoke", POSTGRES_ADMIN_USER="postgres",
               MQTT_BACKEND_USERNAME="nova_backend_svc", NOVA_MQTT_CERT_DIR=str(cert_dir),
               NOVA_WEB_CERT_DIR=str(cert_dir), NOVA_MQTT_PASSWORD_FILE=str(directory / "passwd"),
               NOVA_MQTT_TRUSTSTORE=str(directory / "trust.p12"))
    cert = cert_dir / "fullchain.pem"
    subprocess.run([openssl, "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "1",
                    "-subj", "/CN=localhost", "-addext", "subjectAltName=DNS:mosquitto,DNS:localhost,IP:127.0.0.1",
                    "-keyout", str(cert_dir / "privkey.pem"), "-out", str(cert)], check=True,
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    # Linux broker runs as a different UID. The host's TemporaryDirectory stays private.
    if os.name == "posix":
        (cert_dir / "privkey.pem").chmod(0o644)
    # JSSE loads this CA-only store without a password. Never put private keys here.
    subprocess.run([keytool, "-J-Dkeystore.pkcs12.certProtectionAlgorithm=NONE",
                    "-J-Dkeystore.pkcs12.macAlgorithm=NONE", "-importcert", "-noprompt",
                    "-alias", "smoke", "-file", str(cert),
                    "-storetype", "PKCS12", "-keystore", env["NOVA_MQTT_TRUSTSTORE"],
                    "-storepass", "changeit"], check=True, capture_output=True)
    salt = secrets.token_bytes(12)
    digest = hashlib.pbkdf2_hmac("sha512", env["MQTT_BACKEND_PASSWORD"].encode(), salt, 101)
    b64 = lambda data: base64.b64encode(data).decode()
    (directory / "passwd").write_text(f"nova_backend_svc:$7$101${b64(salt)}${b64(digest)}\n")
    override = directory / "override.yaml"
    services = ["postgres", "mosquitto", "backend", "ai-engine", "ai-migrate", "web", "nginx"]
    lines = ["services:"]
    for name in services:
        lines.extend([f"  {name}:", f"    container_name: {project}-{name}"])
        if name in {"backend", "web", "ai-engine", "ai-migrate"}:
            lines.append(f"    image: nova-aiot-prod-{name}:latest")
        if name == "nginx":
            lines.append('    ports: !override ["127.0.0.1::443"]')
        if name == "mosquitto":
            lines.append("    ports: !reset []")
    override.write_text("\n".join(lines) + "\n", encoding="utf-8")
    compose = ["docker", "compose", "--env-file", str(override.with_name("empty.env")),
               "-p", project, "-f", str(COMPOSE), "-f", str(override)]
    override.with_name("empty.env").touch()
    try:
        subprocess.run(compose + ["up", "-d", "--no-build"], env=env, check=True, timeout=240)
        binding = subprocess.check_output(compose + ["port", "nginx", "443"], env=env, text=True)
        port = int(binding.split(":")[-1])
        context = ssl.create_default_context(cafile=str(cert))
        # The Compose port is IPv4-only. Avoid timing an IPv6 loopback connection retry.
        def request(method, path, body=None, headers=None):
            conn = http.client.HTTPSConnection("127.0.0.1", port, context=context, timeout=5)
            try:
                conn.request(method, path, body, headers=headers or {})
                resp = conn.getresponse()
                return resp.status, resp.read()
            finally:
                conn.close()
        for _ in range(60):
            try:
                if request("GET", "/api/v1/health")[0] == 200:
                    break
            except OSError:
                pass
            time.sleep(2)
        else:
            raise RuntimeError("Backend HTTPS health timed out")
        if request("GET", "/internal/v1/health")[0] != 403:
            raise RuntimeError("Internal AI route accessible via public gateway")
        status, payload = request("POST", "/api/v1/auth/register", json.dumps({
            "email": "operator@example.invalid", "password": secrets.token_hex(16) + "Aa!",
            "displayName": "Smoke operator"}), {"Content-Type": "application/json"})
        if status not in (200, 201):
            raise RuntimeError(f"Registration returned HTTP {status}")
        token = json.loads(payload)["accessToken"]
        verify_robot_round_trip(request, f"wss://127.0.0.1:{port}", context, token)
        for _ in range(15):
            broker = subprocess.check_output(compose + ["logs", "--no-color", "mosquitto"], env=env)
            if b"as nova-backend-mqtt-in-" in broker and b"u'nova_backend_svc'" in broker:
                break
            time.sleep(2)
        else:
            raise RuntimeError("Missing authenticated backend MQTT/TLS connection")
        print("HTTPS health, route isolation, registration, WSS and backend MQTT/TLS verified")
        timings = []
        for _ in range(30):
            start = time.perf_counter()
            if request("GET", "/api/v1/ota/releases", headers={"Authorization": "Bearer " + token})[0] != 200:
                raise RuntimeError("Authenticated manifest list failed")
            timings.append((time.perf_counter() - start) * 1000)
        print(f"GET OTA releases, 30 sequential new TLS connections, "
              f"p50={statistics.median(timings):.1f} ms, p95={sorted(timings)[28]:.1f} ms")
        for service in ("backend", "ai-engine", "postgres"):
            memory = subprocess.check_output(["docker", "stats", "--no-stream", "--format",
                                              "{{.MemUsage}}", f"{project}-{service}"], text=True)
            print(f"{service} memory after benchmark: {memory.strip()}")
    finally:
        subprocess.run(compose + ["down", "--volumes"], env=env, check=True, timeout=120)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--openssl", default="openssl")
    parser.add_argument("--keytool", default="keytool")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory() as tmp:
        smoke(Path(tmp), args.openssl, args.keytool)
