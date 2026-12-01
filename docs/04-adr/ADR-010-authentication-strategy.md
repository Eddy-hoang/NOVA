# ADR-010: Chiến lược Xác thực Đa tầng (JWT + RBAC + Service Auth + Device Token)

## Status
Accepted (2026-12-01)

## Context
Hệ thống có 4 đối tượng gọi API khác nhau: Web/Mobile User, Robot ESP32-S3, IoT Nodes và nội bộ Spring Boot → Python AI Engine.

## Decision
Áp dụng 3 cơ chế xác thực chuyên biệt:
1. **User Clients (Web/Mobile):** Spring Security stateless JWT Access Token (15m) + hashed Refresh Token rotation + RBAC (`ROLE_USER`, `ROLE_ADMIN`) + `tenant_id` isolation.
2. **Robot & IoT Devices:** Device credentials cấp riêng lúc provisioning (`deviceToken` cho WSS và MQTT username/password hoặc client cert cho MQTT/TLS).
3. **Service-to-Service (Java ↔ Python):** Header `X-Internal-Auth` chứa internal JWT ký riêng giữa hai service, kết hợp cách ly mạng nội bộ Docker.

## Alternatives
1. **Session Cookie truyền thống cho cả Mobile & Robot:** Không phù hợp cho Flutter Mobile và vi điều khiển ESP32-S3.

## Rationale
Chuẩn mực cho hệ thống Enterprise + IoT hiện đại, dễ mở rộng và kiểm soát thu hồi quyền từng thiết bị/phiên.

## Consequences
- **Tích cực:** Tách biệt hoàn toàn quyền người dùng, quyền thiết bị và quyền nội bộ dịch vụ.
- **Tiêu cực:** Cần quản lý rotation khóa ký và thời hạn token cẩn thận.

## References
- [Security & Privacy Design](../02-architecture/security-and-privacy-design.md)
