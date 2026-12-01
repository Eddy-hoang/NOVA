# Chính sách Bảo mật (Security Policy) — NOVA AIoT

## 1. Báo cáo lỗ hổng bảo mật
Không mở Public Issue cho các lỗ hổng bảo mật liên quan đến xác thực, quyền điều khiển thiết bị IoT, camera/micro hoặc lộ khóa bí mật. Hãy báo cáo riêng cho maintainer dự án kèm mô tả tái hiện tối thiểu.

## 2. Nguyên tắc bảo mật cốt lõi trong thiết kế
1. **Không sử dụng tài khoản DB superuser ở runtime:** Java chỉ kết nối qua `nova_core_app`, Python chỉ kết nối qua `nova_ai_app`.
2. **AI Tool Calling Guardrails:** Mọi yêu cầu điều khiển IoT hoặc thao tác dữ liệu do LLM/Python đề xuất **bắt buộc** phải đi qua tầng xác thực quyền sở hữu, kiểm tra schema tham số, rate-limit và ghi Audit Log tại Java Spring Boot trước khi phát lệnh MQTT.
3. **Device & Transport Security:** Kết nối từ bên ngoài dùng HTTPS/WSS và MQTT/TLS; áp dụng MQTT Topic ACL theo `tenantId`/`deviceId`.
4. **Privacy-by-Design cho Camera & Micro:** Không ghi âm/ghi hình ngầm ngoài trạng thái được người dùng kích hoạt rõ ràng (Phase A: Push-to-Talk; Phase B: biểu tượng chỉ báo phần cứng/LED).

Xem chi tiết tại [docs/02-architecture/security-and-privacy-design.md](docs/02-architecture/security-and-privacy-design.md).
