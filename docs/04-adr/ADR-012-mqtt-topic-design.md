# ADR-012: Thiết kế Cây Topic MQTT & ACL Theo Tenant

## Status
Accepted (2026-12-01)

## Context
Trong hệ thống nhiều thiết bị và nhiều hộ gia đình (tenants), nếu đặt topic phẳng như `nova/lamp/cmd` sẽ dễ xảy ra xung đột tên thiết bị hoặc thiết bị nhà A nghe trộm lệnh nhà B.

## Decision
Chuẩn hóa cây topic theo mẫu `nova/{tenantId}/devices/{deviceId}/{channel}` với 5 kênh: `command`, `ack`, `state` (retained), `telemetry`, `lwt` (retained). Kết hợp Mosquitto ACL giới hạn mỗi thiết bị chỉ truy cập đúng nhánh `{tenantId}/{deviceId}` của nó.

## Alternatives
1. **Topic phẳng theo tên thiết bị:** Không an toàn và không hỗ trợ multi-tenant.

## Rationale
Đảm bảo cô lập dữ liệu cấp tầng giao vận MQTT, đồng bộ tự nhiên với cấu trúc `tenant_id` trong PostgreSQL.

## Consequences
- **Tích cực:** Ngăn chặn thiết bị đọc trộm/gửi giả mạo lệnh sang tenant khác ở cấp Broker.
- **Tiêu cực:** Payload cấu hình MQTT cấp cho thiết bị sau provision phải chứa `tenantId` và `deviceId`.

## References
- [WebSocket, MQTT & Audio Protocol](../03-contracts/websocket-mqtt-protocol.md)
