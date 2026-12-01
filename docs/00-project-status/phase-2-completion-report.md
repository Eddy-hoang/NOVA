# Phase 2 Completion Report — Java Backend Foundation & Device Simulation

> **Ngày báo cáo:** 2026-12-01  
> **Trạng thái Tổng thể Phase 2:** **Completed — Pending Phase 2 Review Gate** *(Đạt 100% Definition of Done cho Phase 2)*

---

## 1. Executive Summary
Phase 2 đã hoàn thành toàn bộ các mục tiêu trọng tâm: dựng và kiểm chứng hạ tầng PostgreSQL + `pgvector` và Mosquitto MQTT (`M2.1`), khởi tạo và biên dịch thành công **Java 21 + Spring Boot 4.1.0 Modular Monolith** qua Maven Wrapper (`M2.2`), triển khai đầy đủ Authentication/JWT/RBAC (`M2.3`), Robot Registry/Pairing/WebSocket (`M2.4`, `M2.5`), MQTT IoT Command/ACK/Telemetry/LWT (`M2.6`), vượt qua **4/4 Testcontainers Integration Tests**, **8/8 Simulator `pytest`**, và kịch bản **E2E 21 bước thực tế** (`M2.7`).

---

## 2. Milestone Completion Status (`M2.0` – `M2.8`)

| Milestone | Mô tả | Trạng thái | Kết quả xác minh |
| :---: | :--- | :---: | :--- |
| `M2.0` | Environment readiness | **Complete** | Dùng **JDK 21 (`JBR-21.0.5`)** + Maven từ IntelliJ IDEA; Docker Engine `29.7.2` chạy; xử lý xung đột port `5432` → `5433` |
| `M2.1` | Infrastructure runtime verification | **Complete** | `nova-postgres` & `nova-mosquitto` `healthy`; xác minh tách schema `core`/`ai`, mật khẩu có `'`, ACL MQTT 2 chiều |
| `M2.2` | Spring Boot startup & Flyway migrations | **Complete** | `mvnw.cmd` + Spring Boot `4.1.0` BOM; Flyway chạy sạch `V1` & `V2` trên PostgreSQL 16 |
| `M2.3` | Authentication & Authorization | **Complete** | Register, Login, Refresh Rotation + Reuse Detection, Logout, `/users/me`, RFC 9457 |
| `M2.4` | Robot Registry & Pairing | **Complete** | One-time Pairing Code (TTL 10m, max 5 attempts), Device Credential SHA-256, Settings, Events, IDOR isolation |
| `M2.5` | Robot Simulator & WebSocket | **Complete** | `tools/robot-simulator` kết nối `/ws/robot`, heartbeat, settings ACK, offline transition |
| `M2.6` | MQTT & IoT Simulator | **Complete** | Spring Integration MQTT + Paho `1.2.5`, QoS 1 non-retained, `X-Idempotency-Key`, ACK/Telemetry/LWT |
| `M2.7` | Integration, Security & E2E Acceptance | **Complete** | `AuthIntegrationTest`, `RobotAndSecurityIntegrationTest`, `IotCommandIntegrationTest`, `TenantMigrationTest` + E2E 21 bước **PASS** |
| `M2.8` | Documentation & Review Gate | **Complete** | Đã cập nhật `apps/backend/README.md`, `project-progress.md` và báo cáo này |

---

## 3. Environment Readiness
- **JDK & Build:** `OpenJDK JBR-21.0.5` (`javac 21.0.5`) + Maven Wrapper (`mvnw.cmd`) trong `apps/backend/`.
- **Docker:** `Client 29.7.2` / `Server 29.7.2` (WSL2 backend, không bật Kubernetes).
- **Simulators & Validation:** `Python 3.13.5` với `.venv-tools` và `tools/.venv-sim`.
- **Cấu hình mạng cục bộ:** PostgreSQL Docker map `127.0.0.1:5433` (tránh PostgreSQL Windows đang chiếm `5432`); Mosquitto map `127.0.0.1:1883`; Backend chạy `127.0.0.1:8080`. *(Lưu ý: môi trường dev dùng transport nội bộ/loopback; HTTPS/WSS/MQTT-TLS bắt buộc khi lên staging/production).*

---

## 4. Files Created and Modified
- **Root & Infra:** `.gitignore` (thêm `tools/.venv-sim/` & `infrastructure/mosquitto/config/passwd`), `.env.example` (`POSTGRES_PORT=5433`), `infrastructure/docker-compose.yml` (thêm `mem_limit`), `infrastructure/mosquitto/config/acl.conf`.
- **Java Backend (`apps/backend/`):** `pom.xml`, `mvnw`, `mvnw.cmd`, `.mvn/`, `README.md`, `application.yml`, `V1__init_phase2_core_tables.sql`, `V2__enforce_iot_tenant_foreign_keys.sql`, `NovaApplication.java`, các package `common`, `audit`, `security`, `user`, `auth`, `robot`, `realtime`, `iot`, `integration.mqtt`, và 4 Integration Tests (`AuthIntegrationTest`, `RobotAndSecurityIntegrationTest`, `IotCommandIntegrationTest`, `TenantMigrationTest`).
- **Simulators (`tools/`):** `tools/robot-simulator/` (`robot_sim/*`, `tests/test_robot_sim.py`, `README.md`), `tools/iot-simulator/` (`iot_sim/*`, `tests/test_iot_sim.py`, `README.md`).
- **E2E & Scripts:** `tests/e2e_phase2.py`, `scripts/{infra-up.ps1,infra-down.ps1,backend-build.ps1,backend-run.ps1,run-robot-simulator.ps1,run-iot-simulator.ps1,validate-phase2.ps1}`.

---

## 5. Implemented Features
- **Auth & Users:** `/api/v1/auth/{register,login,refresh,logout}`, `/api/v1/users/me` (BCrypt password hashing, HS256 JWT Access Token, SHA-256 Refresh Token Rotation + Reuse Detection).
- **Robot Registry & Realtime:** `/api/v1/robots` (`GET`, `POST /pairing-tokens`, `POST /provision`, `GET /{robotId}`, `PATCH /{robotId}/settings`, `GET /{robotId}/events`), WebSocket `/ws/robot` & `/ws/client` (cô lập theo `tenantId`).
- **IoT & MQTT:** `/api/v1/devices` (`GET` phân trang, `POST`, `GET /{id}`, `POST /{id}/commands` với `X-Idempotency-Key`, `GET /{id}/commands/{cmdId}`), Spring Integration MQTT (`nova/{tenantId}/devices/{deviceId}/{command,ack,state,telemetry,lwt}`).
- **Error Handling & Audit:** Chuẩn **RFC 9457 `ProblemDetail`** (`application/problem+json`) kèm `requestId`, `errorCode`, `timestamp`; ghi `core.audit_logs` cho đăng ký, đăng nhập sai, reuse token, provision, đổi settings, gửi lệnh IoT, ACK và từ chối truy cập chéo tenant.

---

## 6. Architecture Decisions
Tuân thủ 100% các ADR từ Phase 0 (Modular Monolith Feature-first `com.nova.*`, Spring Boot `4.1.0` BOM, tách role `nova_core_app` vs `nova_core_migrator`, không dùng Redis mặc định, không dùng Kafka/Kubernetes, Simulator-first).

---

## 7. Maven Build Results
- `powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\backend-build.ps1`: **BUILD SUCCESS** (`mvn` biên dịch 52 file nguồn chính + 4 file test, giải quyết sạch các phụ thuộc từ Spring Boot `4.1.0` BOM và `org.eclipse.paho.client.mqttv3:1.2.5`).

---

## 8. Test Results & Counts
- **Phase 1 Validation (`validate-phase1.ps1`):** **PASSED** (59 required paths, 15 ADRs, 89 markdown links, 22 Mermaid blocks, OpenAPI 3.1.0 `OK` x2, `docker compose config` `OK`, `acl.conf` check `OK`).
- **Simulator Unit & Schema Tests (`pytest`):** **8 / 8 PASSED** (`4` Robot Simulator + `4` IoT Simulator).
- **Java Testcontainers Integration Tests (`mvnw test`):** **4 / 4 PASSED (0 failures, 0 errors, 0 skipped)** trên `pgvector/pgvector:pg16`:
  - `AuthIntegrationTest` (1 test): Health, RFC 9457 `401`, Register `201`, Duplicate Email `409`, Login `401`/`200`, `/users/me`, Refresh Rotation & Reuse Detection revoking family.
  - `RobotAndSecurityIntegrationTest` (1 test): Pairing code, Provisioning, Consumed code rejection, Settings update, Cross-tenant IDOR `404`.
  - `IotCommandIntegrationTest` (1 test): Device CRUD, Duplicate code `409`, Cross-tenant `403`, Idempotency deduplication (publish 1 lần), Wrong-device ACK rejection, Valid ACK (`PENDING_ACK` → `ACKNOWLEDGED`), Telemetry ingestion, LWT → `OFFLINE`.
  - `TenantMigrationTest` (1 test): Flyway `V1` & `V2` migration + schema/role isolation checks.
- **Live 21-Step E2E Acceptance (`tests/e2e_phase2.py`):** **PASSED (`E2E_EXIT=0`)**.

---

## 9. Docker Container Health
Quan sát thực tế bằng `docker ps` & `docker stats --no-stream`:
- `nova-postgres` (`pgvector/pgvector:pg16`): **Up (healthy)** (`127.0.0.1:5433->5432/tcp`), CPU `0.00%`, RAM `40.03 MiB / 512 MiB` (`7.82%`).
- `nova-mosquitto` (`eclipse-mosquitto:2`): **Up (healthy)** (`127.0.0.1:1883->1883/tcp`), CPU `0.04%`, RAM `3.617 MiB / 128 MiB` (`2.83%`).

---

## 10. Database Migration Results
- **Docker Postgres (`nova_aiot`):** Extension `vector`, schemas `core` & `ai`, 4 roles (`nova_core_app`, `nova_core_migrator`, `nova_ai_app`, `nova_ai_migrator`, tất cả `rolsuper=false`).
- **Flyway (`core`):** Áp dụng thành công `V1 - init phase2 core tables` (13 bảng) và `V2 - enforce iot tenant foreign keys` (ràng buộc khóa ngoại kép `(tenant_id, device_id)`).

---

## 11. Security Verification
- `nova_core_app` bị PostgreSQL từ chối (`permission denied for schema ai`).
- `nova_ai_app` (mật khẩu thử nghiệm có chứa ký tự `'`) đăng nhập thành công và bị từ chối (`permission denied for schema core`).
- Mosquitto từ chối client anonymous (`Connection Refused: not authorised`); `nova_healthcheck` chỉ đọc `$SYS/broker/uptime`; kiểm thử ACL 2 chiều xác nhận thiết bị `2222...` chỉ publish được vào `nova/4444.../devices/2222.../telemetry` và bị chặn khi publish sang tenant `9999...`.
- Cross-tenant API tests xác nhận User B nhận `403 Forbidden` (IoT) và `404 Not Found` (Robot) khi truy cập tài nguyên User A.

---

## 12. MQTT Integration Results
- Spring Integration MQTT (`MqttPahoMessageDrivenChannelAdapter` + `MqttPahoMessageHandler`, `QoS 1`, `retained=false` cho command) kết nối ổn định với `nova-mosquitto` dưới tài khoản `nova_backend_svc`.
- Đã kiểm chứng nhận lệnh, ACK tương quan theo `commandId` + `deviceId`, và LWT tự động chuyển trạng thái thiết bị sang `OFFLINE` khi mất kết nối TCP đột ngột.

---

## 13. Robot Simulator Demonstration
Trong lượt chạy E2E thực tế, `Robot Simulator` đã ghép nối bằng mã một lần `IBIQTHYJ`, kết nối `/ws/robot`, chuyển trạng thái Backend sang `ONLINE`, nhận 2 lệnh `SET_VOLUME=75` và `SET_BRIGHTNESS=88` qua WebSocket, trả ACK để Backend ghi `ROBOT_COMMAND_ACK`, và chuyển sang `OFFLINE` ngay khi đóng WebSocket.

---

## 14. IoT Simulator Demonstration
Trong lượt chạy E2E thực tế, `IoT Simulator` (`LIGHT`, `IoT-SIM-33811d6d`) xác thực với Mosquitto bằng tài khoản riêng gắn ACL `tenantId/deviceId`, nhận lệnh `TURN_ON` (`commandId=e3010f15-01db-4319-98d8-384737ef8c91`), bật đèn (`power=ON`), trả ACK QoS 1 để Backend cập nhật `ACKNOWLEDGED` + `ONLINE`, và kích hoạt LWT `OFFLINE` khi ngắt socket đột ngột.

---

## 15. End-to-End Acceptance Results
- Kịch bản 21 bước trong [tests/e2e_phase2.py](../../tests/e2e_phase2.py): **21/21 bước PASSED** (đã xác minh trực tiếp dữ liệu lưu trong PostgreSQL `core.users`, `core.robots`, `core.device_settings`, `core.iot_devices`, `core.device_commands`, `core.audit_logs` bằng `nova_core_app`).

---

## 16. Resource Usage
- **Docker Containers:** Tổng RAM Postgres + Mosquitto ~`43.65 MiB` (rất nhẹ so với giới hạn `640 MiB` cấp cho 2 container).
- **Backend JVM (E2E run):** Chạy với `-Xmx512m` cùng các simulator nhẹ không ảnh hưởng bộ nhớ máy 15.68 GB.

---

## 17. Known Limitations
- Kết nối local dùng HTTP/WS/MQTT thường trên loopback `127.0.0.1`; chưa bật TLS/HTTPS/WSS (sẽ cấu hình qua Nginx/certs ở giai đoạn triển khai).
- Các endpoint ngoài phạm vi Phase 2 (`conversations`, `learning/pomodoros`, `reminders` trong `public-api.v1.yaml`) vẫn giữ trạng thái **Design-Only** cho Phase 3+.
- Chưa cài `java` toàn cục trên Windows `PATH`; các script `backend-build.ps1` / `backend-run.ps1` tự động dùng `JBR-21.0.5` từ IntelliJ IDEA.

---

## 18. Remaining Blockers
- **Không còn blocker cho Phase 2.**
- **Chuẩn bị cho Phase 3 (AI Engine):** Khuyến nghị cài song song **Python 3.12** (`winget install Python.Python.3.12`) trước khi khởi tạo `apps/ai-engine`.

---

## 19. Commands to Reproduce the Demo
```powershell
# 1. Bật PostgreSQL & Mosquitto (nếu chưa chạy)
powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\infra-up.ps1

# 2. Chạy toàn bộ kiểm tra Phase 2 (Static + Simulators + Testcontainers Java)
powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\validate-phase2.ps1

# 3. Chạy Backend thủ công (terminal 1) & chạy E2E 21 bước (terminal 2)
powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\backend-run.ps1
d:\AIOT\tools\.venv-sim\Scripts\python.exe d:\AIOT\tests\e2e_phase2.py
```

---

## 20. Phase 3 Readiness
- **Sẵn sàng chuyển sang Phase 3 (Python AI Engine & Voice MVP Phase A)** ngay sau khi bạn duyệt **Phase 2 Review Gate**.
