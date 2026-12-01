# Phase 2 Completion Report — Java Backend Foundation & Device Simulation

> **Ngày báo cáo:** 2026-12-01  
> **Trạng thái Tổng thể Phase 2:** **Blocked / Partially Complete** *(Chưa đạt Definition of Done — bị chặn tại M2.0 do máy chưa cài JDK 21 và Docker Desktop chưa chạy)*

---

## 1. Executive Summary
Trong lượt triển khai Phase 2, các thành phần không phụ thuộc JDK 21 và Docker Engine đã được xây dựng và kiểm thử thành công — nổi bật là bộ **Robot Simulator** (`tools/robot-simulator`), **IoT Simulator** (`tools/iot-simulator`), khung khởi tạo tối thiểu **M2.2 Spring Boot + Flyway SQL** (`apps/backend`), tối ưu giới hạn RAM trong `docker-compose.yml` và bộ PowerShell scripts vận hành. Tuy nhiên, theo đúng nguyên tắc không báo cáo thành công khi chưa chạy được thực tế, **Phase 2 vẫn ở trạng thái Blocked tại M2.0** cho tới khi bạn cài **Eclipse Temurin JDK 21** và khởi động **Docker Desktop**.

---

## 2. Milestone Completion Status (`M2.0` – `M2.8`)

| Milestone | Mô tả | Trạng thái | Ghi chú thực tế |
| :---: | :--- | :---: | :--- |
| `M2.0` | Environment readiness (JDK 21, Docker, RAM, Ports) | **Partially Blocked** | Đã tìm thấy & dùng **JDK 21 (`JBR-21.0.5`)** + **Maven 3.9.9** tích hợp sẵn trong IntelliJ IDEA; **chỉ còn Docker Daemon tắt** |
| `M2.1` | Infrastructure runtime verification (PG + Mosquitto) | **Partially Complete** | Đã thêm RAM limit & sửa `POSTGRES_PORT=5433`, pass `docker compose config`; **chưa chạy container thật** |
| `M2.2` | Spring Boot startup & Flyway migrations | **Compiled (Wrapper Ready)** | Đã tạo Maven Wrapper (`mvnw.cmd`), sửa Testcontainers 2.x (`testcontainers-junit-jupiter`, `testcontainers-postgresql`) cho Spring Boot `4.1.0`, **`.\mvnw.cmd test-compile` BUILD SUCCESS**; Flyway chạy thật chờ Docker Postgres |
| `M2.3` | Authentication & Authorization (JWT, RBAC) | **Not Started (Deferred)** | Chờ M2.0/M2.2 biên dịch được để viết & test từng slice |
| `M2.4` | Robot Registry & Pairing | **Not Started (Deferred)** | Chờ M2.3 |
| `M2.5` | Robot Simulator (`tools/robot-simulator`) | **Unit Verified** | Đã code đủ state machine, settings, WS client, CLI, deterministic mode; **4/4 pytest PASS** |
| `M2.6` | MQTT & IoT Simulator (`tools/iot-simulator`) | **Unit Verified (Broker Pending)** | Đã code Smart Light, Temp/Humidity Sensors, idempotency, TTL, LWT, MQTT client; **4/4 pytest PASS**; phần Java MQTT integration chờ M2.0 |
| `M2.7` | Integration, Security & E2E Acceptance | **Not Verified (Blocked)** | Chờ JDK 21 + Docker Engine |
| `M2.8` | Documentation & Review Gate | **Completed (Gate Report)** | Đã ghi nhận đầy đủ trạng thái trung thực |

---

## 3. Environment Readiness
- **Có sẵn:** `Python 3.13.5`, `Node.js v22.17.0`, `Docker CLI 29.7.2` + `Compose v5.3.1`, `Git 2.47.1`.
- **Chưa sẵn sàng (Blockers):**
  - `JDK 21 LTS`: `java` / `javac` chưa có trên `PATH`, `JAVA_HOME` trống.
  - `Docker Desktop Daemon`: Chưa khởi động (`npipe:////./pipe/dockerDesktopLinuxEngine` không tồn tại).
- **Xung đột & Tài nguyên:**
  - Cổng `5432` đang bị tiến trình `postgres` cục bộ trên Windows (`PID 9560`) sử dụng → đã đổi mặc định `POSTGRES_PORT=5433` trong `.env.example`.
  - RAM trống lúc kiểm tra: `1.39 GB / 15.68 GB` → đã cấu hình `mem_limit` (`512m` Postgres, `128m` Mosquitto, `128m` Redis) trong `infrastructure/docker-compose.yml`.

---

## 4. Files Created and Modified
- **Modified:** [.env.example](../../.env.example), [.gitignore](../../.gitignore), [infrastructure/docker-compose.yml](../../infrastructure/docker-compose.yml), [project-progress.md](project-progress.md).
- **Backend Skeleton (`apps/backend/`):** `pom.xml`, `README.md`, `src/main/resources/application.yml`, `src/main/resources/db/migration/V1__init_phase2_core_tables.sql`, `src/main/java/com/nova/NovaApplication.java`, `src/main/java/com/nova/common/GlobalExceptionHandler.java`.
- **Robot Simulator (`tools/robot-simulator/`):** `robot_sim/{__init__.py,state.py,client.py,__main__.py}`, `README.md`, `tests/test_robot_sim.py`, `.venv-sim/`.
- **IoT Simulator (`tools/iot-simulator/`):** `iot_sim/{__init__.py,devices.py,mqtt_client.py,__main__.py}`, `README.md`, `tests/test_iot_sim.py`.
- **Scripts (`scripts/`):** `infra-up.ps1`, `infra-down.ps1`, `backend-build.ps1`, `backend-run.ps1`, `run-robot-simulator.ps1`, `run-iot-simulator.ps1`, `validate-phase2.ps1`.
- **Report:** `docs/00-project-status/phase-2-completion-report.md`.

---

## 5. Implemented Features (Thực tế đã chạy được)
- **Robot Simulator (`tools/robot-simulator`):** 6 trạng thái (`IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, `OFFLINE`, `ERROR`), điều chỉnh `volume`/`brightness`, sinh `ACK` & `ws-event` đúng JSON Schema, chế độ `--offline-demo`, `--interactive`, `--deterministic` và WebSocket/REST client.
- **IoT Simulator (`tools/iot-simulator`):** Mô phỏng `LIGHT`, `TEMPERATURE_SENSOR`, `HUMIDITY_SENSOR`; cache `commandId` chống thực thi lặp, kiểm tra hết hạn `ttlSeconds`, từ chối payload sai, sinh LWT & telemetry đúng JSON Schema.
- **Backend Foundation (`apps/backend`):** Khung cấu hình Maven Spring Boot 4.1.0, Flyway SQL 13 bảng `core`, RFC 9457 `ProblemDetail` handler *(chưa biên dịch)*.

---

## 6. Architecture Decisions
Giữ nguyên toàn bộ 15 ADRs từ Phase 0 (Option B, Java 21 + Spring Boot 4.1.x BOM, tách schema `core`/`ai`, không Kafka/Kubernetes/Redis mặc định, Simulator-first).

---

## 7. Maven Build Results
- **PASSED (`.\mvnw.cmd test-compile` — `BUILD SUCCESS`):** Sử dụng `JBR-21.0.5` của IntelliJ IDEA và Spring Boot `4.1.0` BOM; đã sửa tọa độ Testcontainers 2.x (`testcontainers-junit-jupiter`, `testcontainers-postgresql`, resolved `2.0.5`) và biên dịch thành công `NovaApplication.java` + `GlobalExceptionHandler.java`. Chưa chạy Integration/Testcontainers test vì Docker Daemon đang tắt.

---

## 8. Test Results & Counts
- **Phase 1 Validation Suite (`validate-phase1.ps1`):** **PASSED** (59 paths, 15 ADRs, 82 links, 22 Mermaid headers, OpenAPI 3.1.0 `OK` x2, `docker compose config` `OK`, `acl.conf` check `OK`).
- **Robot Simulator (`pytest`):** **4 / 4 PASSED** (`test_robot_sim.py`).
- **IoT Simulator (`pytest`):** **4 / 4 PASSED** (`test_iot_sim.py`, xác thực khớp `mqtt-command.schema.json`, `mqtt-ack.schema.json`, `mqtt-telemetry.schema.json`).
- **Java Unit / Integration / Testcontainers Tests:** **0 executed — BLOCKED** (chưa có JDK 21 & Docker Daemon).

---

## 9. Docker Container Health
- **NOT VERIFIED / BLOCKED:** Docker Engine daemon đang tắt; chưa chạy `nova-postgres` hoặc `nova-mosquitto`.

---

## 10. Database Migration Results
- **NOT VERIFIED / BLOCKED:** Đã viết `V1__init_phase2_core_tables.sql` (13 bảng schema `core`), chưa chạy Flyway trên PostgreSQL thật.

---

## 11. Security Verification
- **Static checks PASSED:** `acl.conf` không chứa `nova/+/`; Postgres init script dùng `psql -v` + `format(%I/%L)`.
- **Runtime security tests (JWT, IDOR, DB cross-schema denial, MQTT 2-way ACL):** **NOT VERIFIED / BLOCKED** (chờ JDK 21 + Docker).

---

## 12. MQTT Integration Results
- **Simulator MQTT & Schema Unit Tests:** **PASSED** (4/4 tests).
- **Live Broker + Spring Boot MQTT Integration:** **NOT VERIFIED / BLOCKED** (chờ Docker Mosquitto + JDK 21).

---

## 13. Robot Simulator Demonstration
Đã kiểm chứng qua `--offline-demo` và `pytest`: chuyển đổi trạng thái `OFFLINE -> IDLE -> LISTENING -> THINKING -> SPEAKING -> IDLE -> OFFLINE`, chỉnh `volume=70`, `brightness=90`, sinh `ACK` và `ws-event` hợp lệ.

---

## 14. IoT Simulator Demonstration
Đã kiểm chứng qua `--offline-demo` và `pytest`: bật đèn (`TURN_ON`), phát hiện trùng lặp `commandId` (không đổi state lần 2), từ chối lệnh quá hạn `COMMAND_EXPIRED`, và phát telemetry cảm biến hợp lệ JSON Schema.

---

## 15. End-to-End Acceptance Results
- **NOT VERIFIED / BLOCKED:** Kịch bản E2E 21 bước (Backend + PostgreSQL + Mosquitto + Simulators) chưa thể thực thi vì thiếu JDK 21 và Docker Daemon.

---

## 16. Resource Usage
- **Thực tế môi trường `.venv-sim`:** Chỉ cài 5 thư viện nhẹ (`paho-mqtt`, `websockets`, `httpx`, `jsonschema`, `pytest`), không cài AI/ML packages.
- **Container memory limits đã cấu hình:** Postgres `512 MB`, Mosquitto `128 MB`, Redis `128 MB` (profile `cache` tắt mặc định).

---

## 17. Known Limitations
- `apps/backend` mới dừng ở khung tối thiểu M2.2 (`NovaApplication` + `GlobalExceptionHandler` + `V1` SQL) để tuân thủ quy tắc *không viết hàng loạt code Java chưa thể compile*.
- Artifact Spring Integration MQTT client cho Spring Boot 4.1.x chưa được kiểm chứng Maven resolution.

---

## 18. Remaining Blockers
1. **Cài Eclipse Temurin JDK 21 LTS** (`java`, `javac`, `JAVA_HOME`).
2. **Khởi động Docker Desktop** (`dockerDesktopLinuxEngine`).
3. **Tạo `.env` và tệp Mosquitto `passwd`** theo hướng dẫn trước khi chạy `infra-up.ps1`.

---

## 19. Commands to Reproduce Current Demo & Unblock Phase 2
```powershell
# Chạy offline demo hiện có (không cần JDK/Docker)
powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\run-robot-simulator.ps1 -OfflineDemo
powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\run-iot-simulator.ps1 -OfflineDemo
powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\validate-phase2.ps1

# Sau khi bạn cài JDK 21 & bật Docker Desktop:
# 1. Cài JDK 21: winget install EclipseAdoptium.Temurin.21.JDK
# 2. Mở Docker Desktop
# 3. Copy .env.example -> .env (đổi mật khẩu CHANGE_ME_*), tạo Mosquitto passwd
# 4. Bật hạ tầng: powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\infra-up.ps1
```

---

## 20. Phase 3 Readiness
- **Chưa sẵn sàng cho Phase 3 (AI Engine):** Cần hoàn thành nốt `M2.0`–`M2.7` của Phase 2 (Java Backend biên dịch, Auth, Robot/IoT MQTT thật và E2E pass) trước khi bước vào Phase 3.
