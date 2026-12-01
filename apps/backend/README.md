# NOVA AIoT — Java Business Backend (`apps/backend`)

> **Trạng thái hiện tại:** Phase 2 (`M2.2`–`M2.6`) — Modular Monolith chạy trên Java 21 LTS + Spring Boot `4.1.0` BOM + Maven Wrapper (`mvnw.cmd`).

## Package Layout (`com.nova.*`)
- `common`: `ApiException`, `GlobalExceptionHandler` (RFC 9457 `ProblemDetail`), `RequestIdFilter`, `HealthController`, `TenantRealtimeEvent`.
- `audit`: `AuditLog`, `AuditService` (`record` & `recordIsolated`).
- `security`: `NovaSecurityProperties`, `JwtService` (HS256 + SHA-256 token hashing), `CurrentUser`, `SecurityConfig`.
- `user` & `auth`: `Tenant`, `User`, `UserRole`, `RefreshToken`, `AuthService` (register, login, refresh rotation + reuse detection, logout), `AuthController`, `UserController`.
- `robot`: `Robot`, `DeviceCredential`, `DeviceSettings`, `DevicePairingSession`, `DeviceEvent`, `RobotService`, `RobotController`.
- `realtime`: `WebSocketConfig`, `RobotWebSocketHandler` (`/ws/robot`), `ClientWebSocketHandler` (`/ws/client`, cô lập theo `tenantId`).
- `iot` & `integration.mqtt`: `IotDevice`, `DeviceCommand`, `TelemetryRecord`, `IotDeviceService`, `IotDeviceController`, `MqttIntegrationConfig` (Spring Integration MQTT + Paho `1.2.5`, QoS 1 non-retained).

## Lệnh Chạy & Kiểm thử Nhanh (Windows)
```powershell
# 1. Bật PostgreSQL + Mosquitto
powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\infra-up.ps1

# 2. Biên dịch & chạy Testcontainers Integration Tests
powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\backend-build.ps1

# 3. Khởi chạy Backend (đọc cấu hình từ d:\AIOT\.env)
powershell -ExecutionPolicy Bypass -File d:\AIOT\scripts\backend-run.ps1
```
