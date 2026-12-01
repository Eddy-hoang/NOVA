# ADR-011: Quy trình Ghép nối Thiết bị An toàn (Device Provisioning)

## Status
Accepted (2026-12-01)

## Context
Robot ESP32-S3 và các node IoT không thể hardcode mật khẩu Wi-Fi hay token chủ nhà trong firmware trước khi xuất xưởng/cài đặt.

## Decision
Sử dụng quy trình **Pairing Token một lần (One-time Short-lived Pairing Code)**:
1. Người dùng đã đăng nhập gọi `POST /api/v1/robots/pairing-tokens` nhận mã ngắn hạn (TTL 10 phút).
2. Robot khởi động ở chế độ cấu hình (Wi-Fi SoftAP Captive Portal hoặc BLE ở giai đoạn nâng cao) nhận Wi-Fi SSID/Password và `pairingCode`.
3. Robot gọi `POST /api/v1/robots/provision` gửi `{ hardwareUid, pairingCode, firmwareVersion }` → Java xác thực mã, gán `tenantId` và cấp `deviceToken` + cấu hình MQTT Broker riêng.

## Alternatives
1. **Hardcode token trong `.h` của firmware:** Dễ lộ secret khi chia sẻ code và không hỗ trợ nhiều người dùng.

## Rationale
Bảo mật, hỗ trợ multi-tenant và dễ dùng cho cả người dùng phổ thông lẫn Robot Simulator.

## Consequences
- **Tích cực:** Thu hồi được quyền từng robot riêng lẻ nếu bị mất cắp thiết bị.
- **Tiêu cực:** Cần thêm màn hình/API cấu hình ban đầu trên firmware.

## References
- [UML & Sequence Diagrams](../02-architecture/uml-and-sequences.md)
