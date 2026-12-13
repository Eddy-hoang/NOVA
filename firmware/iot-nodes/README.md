# NOVA AIoT — Low-Voltage IoT Node Firmware Templates (`firmware/iot-nodes/`)

Modular ESP-IDF C firmware templates for NOVA AIoT peripheral nodes communicating exclusively with the Java Spring Boot Business Backend over Eclipse Mosquitto MQTT/TLS.

The environmental node reports `sensorReady: false` while its pins and calibrated driver are pending verification. Use the IoT simulator to exercise temperature and humidity telemetry in development.

> [!CAUTION]
> **LOW-VOLTAGE HARDWARE SAFETY NOTICE (3.3V / 5V DC ONLY)**
> These firmware templates are strictly for **low-voltage DC prototypes**:
> - `smart-light/`: 3.3V GPIO LED (with a 220–330 Ohm series current-limiting resistor) or a 5V logic-level DC LED/PWM module.
> - `env-sensor/`: 3.3V DC BME280 (I2C) or DHT22 (1-Wire GPIO) environmental sensor with 3.3V pull-up resistors.
>
> **NEVER** wire ESP32/ESP32-S3 GPIOs, breadboards, or these templates to household mains electricity. All GPIO defaults in this directory are marked `TBD` and must be verified against your specific devkit schematic before flashing (avoiding reserved Flash GPIO26–32, Octal PSRAM GPIO33–37, UART0 GPIO43–44, USB OTG GPIO19–20, and strapping pins GPIO0, GPIO45, GPIO46).

---

## 1. Architecture & Responsibility Boundaries

```text
[ESP32 / ESP32-S3 IoT Node]
   │  MQTT/TLS (port 8883, NVS username/password + CA cert)
   ▼
[Eclipse Mosquitto Broker]  (per-device ACL, no '+' tenant wildcards)
   │
   ▼
[Java Spring Boot Backend (apps/backend)]
   ├── Validates ownership, allowlist, rate-limits, and audit logs
   ├── Publishes QoS 1 non-retained commands -> .../command
   └── Consumes .../ack, .../state, .../telemetry, .../lwt
```

- **Java Spring Boot** is the sole publisher of IoT commands (`nova_backend_svc`). Python AI Engine never publishes directly to MQTT.
- **Nodes** validate every incoming command (`version`, `deviceId`, UUID format, `commandId` idempotency cache, and expiration window) before toggling any hardware output.

---

## 2. Directory Layout

```text
firmware/iot-nodes/
├── README.md
├── shared/
│   ├── CMakeLists.txt          # ESP-IDF reusable component definition
│   ├── nova_iot_mqtt.h         # Shared MQTT client, NVS config, ACK & telemetry API
│   └── nova_iot_mqtt.c         # Protocol implementation (zero dynamic JSON heap churn)
├── smart-light/
│   ├── CMakeLists.txt          # ESP-IDF project (pulls ../shared via EXTRA_COMPONENT_DIRS)
│   └── main/
│       ├── CMakeLists.txt
│       └── app_main.c          # Low-voltage 3.3V/5V LEDC PWM node (TURN_ON, TURN_OFF, SET_BRIGHTNESS, SYNC_STATE)
├── env-sensor/
│   ├── CMakeLists.txt          # ESP-IDF project (pulls ../shared via EXTRA_COMPONENT_DIRS)
│   └── main/
│       ├── CMakeLists.txt
│       └── app_main.c          # Low-voltage 3.3V BME280/DHT22 periodic telemetry node
└── tests/
    ├── host_stubs/esp_err.h    # Minimal host stub for native GCC unit execution
    ├── c_iot_test_runner.c     # Host C harness compiling & running shared/nova_iot_mqtt.c
    └── test_iot_nodes_contract.py  # Pytest + JSON Schema contract verification suite
```

---

## 3. Canonical MQTT Topics, QoS, Retain & LWT

Matches [docs/03-contracts/websocket-mqtt-protocol.md](../../docs/03-contracts/websocket-mqtt-protocol.md), [MqttIntegrationConfig.java](../../apps/backend/src/main/java/com/nova/integration/mqtt/MqttIntegrationConfig.java), and [infrastructure/mosquitto/config/acl.conf](../../infrastructure/mosquitto/config/acl.conf):

| Topic Pattern | Direction | QoS | Retain | Purpose |
| :--- | :--- | :---: | :---: | :--- |
| `nova/{tenantId}/devices/{deviceId}/command` | Java → Device | `1` | `false` | Non-retained control commands (`commandId`, `issuedAt`, `ttlSeconds`) |
| `nova/{tenantId}/devices/{deviceId}/ack` | Device → Java | `1` | `false` | Structured command ACK (`mqtt-ack.schema.json`) |
| `nova/{tenantId}/devices/{deviceId}/state` | Device → Java | `1` | `true` | Reconciled device online status & current state snapshot |
| `nova/{tenantId}/devices/{deviceId}/telemetry` | Device → Java | `0` | `false` | Periodic sensor/device telemetry (`mqtt-telemetry.schema.json`) |
| `nova/{tenantId}/devices/{deviceId}/lwt` | Broker → Java | `1` | `true` | Last Will & Testament offline status (`{"status":"OFFLINE"}`) |

### Connectivity Status & LWT Payload
- On connect, each node registers its MQTT Last Will & Testament on `nova/{tenantId}/devices/{deviceId}/lwt` with **QoS 1**, **retain = `true`**, and payload:
  ```json
  {"status":"OFFLINE"}
  ```
- Immediately after `MQTT_EVENT_CONNECTED`, the node subscribes to `.../command` (**QoS 1**) and publishes its current online state snapshot to `.../state` (**QoS 1**, **retain = `true`**).
- Note on topic ACLs: Mosquitto explicitly binds each device account to `command`, `ack`, `state`, `telemetry`, and `lwt` (status reconciliation uses `state` for online snapshots and `lwt` for offline transitions).

---

## 4. Schema Conformance, Idempotency & Expiration

All payloads strictly validate against `packages/protocol-specs/`:
1. **Command (`mqtt-command.schema.json`):**
   - Validates `version == "1.0"`, `commandId` (UUID), `deviceId == provisioned deviceId`, `action` allowlist (`TURN_ON`, `TURN_OFF`, `SET_BRIGHTNESS`, `SET_SPEED`, `SYNC_STATE`), and ISO-8601 UTC `issuedAt`.
   - **Idempotency cache (`NOVA_IOT_IDEMPOTENCY_CACHE_SIZE = 32`):** If a QoS 1 redelivery carries an already-processed `commandId`, the node **skips** re-executing the hardware callback and republishes the cached ACK JSON verbatim.
   - **Expiration check:** Rejects stale commands when `now > issuedAt + ttlSeconds` (default `15s`, schema bounds `1..300s`), and also honors an optional explicit `expiresAt` ISO-8601 UTC timestamp if provided. Expired commands emit `status: "REJECTED"` with `errorCode: "COMMAND_EXPIRED"`.
2. **ACK (`mqtt-ack.schema.json`):**
   - Wire `status` strictly uses schema enum values `"SUCCESS"`, `"REJECTED"`, or `"ERROR"` (Java `IotDeviceService` maps `"SUCCESS"` → `ACKNOWLEDGED` and `"REJECTED"` / `"ERROR"` → `FAILED` in `core.device_commands`).
   - Always includes `version`, `commandId`, `deviceId`, `status`, `acknowledgedAt`, plus `resultingState` (and `errorCode`/`errorMessage` on rejection or hardware error).
   - After a `SUCCESS` ACK, the node also publishes `resultingState` to `.../state` (QoS 1, retained) for state reconciliation.
3. **Telemetry (`mqtt-telemetry.schema.json`):**
   - Emits `version: "1.0"`, `deviceId`, optional `rssiDbm` (`-120..0`), `uptimeSeconds`, non-empty `metrics` object, and UTC `recordedAt`.

---

## 5. Device Provisioning (NVS) & TLS CA Certificate Setup

**Zero secrets are hardcoded in firmware source code.** Provision each device's NVS partition (`nova_iot` namespace) prior to deployment using ESP-IDF `nvs_partition_gen.py`:

| NVS Key (`nova_iot`) | Type | Description |
| :--- | :--- | :--- |
| `broker_uri` | string | Broker URI, e.g. `mqtts://mqtt.nova.local:8883` (TLS) or local dev `mqtt://<lan-ip>:1883` |
| `tenant_id` | string | Tenant UUID (must match Mosquitto ACL) |
| `device_id` | string | Device UUID (must match Mosquitto ACL & `core.iot_devices.id`) |
| `mqtt_user` | string | Per-device Mosquitto username (typically equal to `device_id`) |
| `mqtt_pass` | string | Per-device random high-entropy password generated during provisioning |
| `keepalive_s` | u16 | Optional MQTT keepalive seconds (default `30`, minimum `5`) |

### TLS CA Certificate Setup (`mqtts://`)
1. Place your Mosquitto Root CA PEM file outside source control (e.g., `certs/nova_root_ca.pem`, gitignored).
2. Embed it into the firmware binary via `EMBED_TXTFILES` in `main/CMakeLists.txt` (or store in encrypted NVS) and pass the null-terminated PEM pointer to `cfg.ca_cert_pem` before calling `nova_iot_mqtt_init()`.
3. `nova_iot_mqtt_start()` attaches `cfg.ca_cert_pem` to `mqtt_cfg.broker.verification.certificate` with `skip_cert_common_name_check = false` so server certificates are strictly verified.
4. Enable ESP-IDF SNTP UTC clock synchronization after Wi-Fi association so TLS certificate validity checks and command TTL/expiration checks have accurate UTC time.

---

## 6. Building & Host-Side Contract Verification

### ESP-IDF Firmware Build (requires ESP-IDF v5.x environment)
```bash
# Smart Light node
cd firmware/iot-nodes/smart-light
idf.py set-target esp32s3
idf.py build

# Environmental Sensor node
cd firmware/iot-nodes/env-sensor
idf.py set-target esp32s3
idf.py build
```

### Host-Side Contract & C Unit Verification (no ESP-IDF hardware required)
Compiles `shared/nova_iot_mqtt.c` natively with GCC (`-Wall -Wextra -Werror -std=gnu11`) and validates all emitted JSON payloads against `packages/protocol-specs/mqtt-*.schema.json`:

```powershell
d:\AIOT\tools\.venv-sim\Scripts\pytest.exe -v d:\AIOT\firmware\iot-nodes\tests
```
